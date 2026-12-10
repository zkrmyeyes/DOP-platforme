import { afterEach, describe, expect, it, vi } from 'vitest'
import { download, filenameFrom, request, setTokenProvider, setUnauthorizedHandler, upload } from './client'
import { ApiError, MESSAGES } from './errors'

// S84 : client HTTP du front (seul point d'accès à l'API) : en-têtes, jeton, délai, et traduction des erreurs.

type Appel = { url: string; init: RequestInit }

function repondre(status: number, body?: unknown, headers: Record<string, string> = {}) {
  const appels: Appel[] = []
  const texte = body === undefined ? null : typeof body === 'string' ? body : JSON.stringify(body)
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string, init: RequestInit) => {
      appels.push({ url, init })
      return new Response(texte, { status, headers })
    }),
  )
  return appels
}

function entetes(appel: Appel): Record<string, string> {
  return appel.init.headers as Record<string, string>
}

async function erreurDe(promesse: Promise<unknown>): Promise<ApiError> {
  try {
    await promesse
  } catch (error) {
    expect(error).toBeInstanceOf(ApiError)
    return error as ApiError
  }
  throw new Error('la requête aurait dû échouer')
}

afterEach(() => {
  setTokenProvider(() => null)
  setUnauthorizedHandler(() => {})
  vi.useRealTimers()
})

describe('client API', () => {
  it("préfixe /api, envoie le jeton de la session et lit la réponse JSON", async () => {
    const appels = repondre(200, { id: 7 })
    setTokenProvider(() => 'jeton-de-test')

    await expect(request('/declarations/7')).resolves.toEqual({ id: 7 })

    expect(appels[0].url).toBe('/api/declarations/7')
    expect(appels[0].init.method).toBe('GET')
    expect(entetes(appels[0])).toEqual({ Accept: 'application/json', Authorization: 'Bearer jeton-de-test' })
  })

  it('envoie un corps JSON, mais jamais le jeton sur les routes publiques (connexion, inscription)', async () => {
    const appels = repondre(200, { accessToken: 'a' })
    setTokenProvider(() => 'ancien-jeton')

    await request('/auth/login', { method: 'POST', body: { email: 'sara@test.ma' }, authenticated: false })

    expect(entetes(appels[0])).toEqual({ Accept: 'application/json', 'Content-Type': 'application/json' })
    expect(appels[0].init.body).toBe('{"email":"sara@test.ma"}')
  })

  it("un 401 sur une requête authentifiée signale la session expirée au contexte d'authentification", async () => {
    repondre(401, { error: 'Unauthorized' })
    const expiree = vi.fn()
    setUnauthorizedHandler(expiree)

    const erreur = await erreurDe(request('/mes-notifications'))

    expect(erreur).toMatchObject({ kind: 'unauthorized', status: 401, message: MESSAGES.sessionExpired })
    expect(expiree).toHaveBeenCalledOnce()
  })

  it('un 401 à la connexion affiche le message du service, sans déconnecter personne', async () => {
    repondre(401, { error: 'Email ou mot de passe incorrect.' })
    const expiree = vi.fn()
    setUnauthorizedHandler(expiree)

    const erreur = await erreurDe(request('/auth/login', { method: 'POST', body: {}, authenticated: false }))

    expect(erreur.message).toBe('Email ou mot de passe incorrect.')
    expect(expiree).not.toHaveBeenCalled()
  })

  it("un 403 métier garde le message du service, mais pas le « Forbidden » anglais de Spring", async () => {
    repondre(403, { error: "Votre liste n'est pas encore validée." })
    expect((await erreurDe(request('/declarations', { method: 'POST' }))).message).toBe(
      "Votre liste n'est pas encore validée.",
    )

    repondre(403, { error: 'Forbidden' })
    expect(await erreurDe(request('/admin/comptes'))).toMatchObject({ kind: 'forbidden', message: MESSAGES.forbidden })
  })

  it("une erreur serveur n'expose jamais le détail technique ; une page HTML de proxy ne casse pas la lecture", async () => {
    repondre(503, { error: 'Service Unavailable', service: 'workflow-service' })
    expect(await erreurDe(request('/dossiers'))).toMatchObject({ kind: 'server', status: 503, message: MESSAGES.server })

    repondre(400, '<html><body>Bad Request</body></html>')
    expect(await erreurDe(request('/dossiers'))).toMatchObject({ kind: 'client', message: MESSAGES.client, body: null })

    repondre(409, { error: 'Cette déclaration a été modifiée ailleurs.' })
    expect((await erreurDe(request('/declarations/1/brouillon', { method: 'PATCH', body: {} }))).message).toBe(
      'Cette déclaration a été modifiée ailleurs.',
    )
  })

  it('serveur injoignable : erreur « réseau » en français', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))
    expect(await erreurDe(request('/declarations'))).toMatchObject({ kind: 'network', status: null, message: MESSAGES.network })
  })

  it('abandonne une requête sans réponse dans le délai', async () => {
    vi.useFakeTimers()
    vi.stubGlobal(
      'fetch',
      vi.fn(
        (_url: string, init: RequestInit) =>
          new Promise((_resolve, reject) => {
            init.signal?.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError')))
          }),
      ),
    )

    const echec = erreurDe(request('/rapports/lent', { timeoutMs: 50 }))
    await vi.advanceTimersByTimeAsync(50)

    expect(await echec).toMatchObject({ kind: 'timeout', message: MESSAGES.timeout })
  })

  it("envoie les fichiers en multipart : le navigateur fixe lui-même l'en-tête Content-Type", async () => {
    const appels = repondre(201, { id: 3 })
    const form = new FormData()
    form.append('fichier', new Blob(['%PDF-1.7']), 'releve.pdf')

    await expect(upload('/documents', form)).resolves.toEqual({ id: 3 })

    expect(appels[0].init.method).toBe('POST')
    expect(appels[0].init.body).toBe(form)
    expect(entetes(appels[0])).not.toHaveProperty('Content-Type')
  })

  it('télécharge un fichier avec le nom proposé par le serveur', async () => {
    repondre(200, '%PDF-1.7', { 'Content-Disposition': "attachment; filename=\"recu.pdf\"; filename*=UTF-8''re%C3%A7u.pdf" })
    const { blob, filename } = await download('/declarations/7/recepisse')
    expect(filename).toBe('reçu.pdf')
    expect(await blob.text()).toBe('%PDF-1.7')

    repondre(404, { error: 'Document introuvable.' })
    expect((await erreurDe(download('/documents/99'))).message).toBe('Document introuvable.')
  })

  it("lit le nom de fichier de Content-Disposition (RFC 6266), même mal encodé", () => {
    expect(filenameFrom(null)).toBeNull()
    expect(filenameFrom('attachment')).toBeNull()
    expect(filenameFrom('attachment; filename=export.csv')).toBe('export.csv')
    expect(filenameFrom("attachment; filename=\"a.pdf\"; filename*=UTF-8''%E0%A4%A.pdf")).toBe('a.pdf')
  })
})
