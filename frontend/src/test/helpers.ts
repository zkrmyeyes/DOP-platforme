import { vi } from 'vitest'

/** Jeton au format JWT (signature factice : le front ne la vérifie pas). */
export function fakeJwt(payload: Record<string, unknown>): string {
  // JSON encodé en UTF-8 puis en base64url, comme auth-service
  const encode = (value: unknown) =>
    btoa(String.fromCharCode(...new TextEncoder().encode(JSON.stringify(value))))
      .replace(/\+/g, '-')
      .replace(/\//g, '_')
      .replace(/=+$/, '')
  return `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode(payload)}.signature`
}

export function accessToken(role: string, email = 'agent@test.ma', extra: Record<string, unknown> = {}): string {
  return fakeJwt({ sub: email, role, iss: 'dop-auth-service', exp: Math.floor(Date.now() / 1000) + 900, ...extra })
}

type Reponse = { status: number; body?: unknown; headers?: Record<string, string> }

/**
 * Remplace fetch : chaque appel reçoit la réponse prévue pour son chemin (dans l'ordre, pour un même chemin).
 * Une clé « MÉTHODE /chemin » (ex. « PATCH /declarations/1/brouillon ») l'emporte sur la clé « /chemin » seule.
 * Un corps Blob est renvoyé tel quel (téléchargements) ; un corps de requête non JSON (FormData) est gardé brut.
 */
export function mockApi(routes: Record<string, Reponse[]>) {
  const appels: { method: string; path: string; body: unknown }[] = []
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const path = String(input).replace(/^\/api/, '')
    const method = (init?.method ?? 'GET').toUpperCase()
    appels.push({ method, path, body: lireCorps(init?.body) })
    const file = routes[`${method} ${path}`] ?? routes[path]
    const reponse = file?.shift()
    if (!reponse) throw new Error(`Appel inattendu : ${method} ${path}`)
    if (reponse.body instanceof Blob)
      // le Blob de jsdom n'est pas celui de Node : on passe ses octets
      return new Response(await reponse.body.arrayBuffer(), { status: reponse.status, headers: reponse.headers })
    return new Response(reponse.body === undefined ? null : JSON.stringify(reponse.body), {
      status: reponse.status,
      headers: { 'Content-Type': 'application/json', ...reponse.headers },
    })
  })
  vi.stubGlobal('fetch', fetchMock)
  return appels
}

function lireCorps(body: BodyInit | null | undefined): unknown {
  if (body == null) return undefined
  if (typeof body !== 'string') return body
  try {
    return JSON.parse(body)
  } catch {
    return body
  }
}
