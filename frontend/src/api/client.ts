import { ApiError, MESSAGES } from './errors'

// Seul endroit du front qui connaît le préfixe de l'API.
// En dev, Vite relaie /api vers la gateway ; en production, nginx fait de même.
const API_PREFIX = '/api'
const DEFAULT_TIMEOUT_MS = 10_000

// Le jeton vit en mémoire dans le contexte d'authentification (ticket S42),
// jamais dans localStorage. Le client ne fait que le lire via ce fournisseur.
let tokenProvider: () => string | null = () => null
// Appelé quand une requête authentifiée reçoit un 401 : le contexte d'authentification déconnecte l'utilisateur.
let unauthorizedHandler: () => void = () => {}

export function setTokenProvider(provider: () => string | null): void {
  tokenProvider = provider
}

export function setUnauthorizedHandler(handler: () => void): void {
  unauthorizedHandler = handler
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  timeoutMs?: number
  /**
   * true (défaut) : ajoute le jeton s'il existe, et traite un 401 comme une session expirée.
   * false : pour login et register, où un 401 signifie « identifiants invalides ».
   */
  authenticated?: boolean
}

// Lit le corps JSON sans jamais lever d'erreur (corps vide, HTML d'un proxy, etc.).
async function readBody(response: Response): Promise<unknown> {
  try {
    const text = await response.text()
    return text ? JSON.parse(text) : null
  } catch {
    return null
  }
}

// Extrait le message d'erreur du backend ({ "error": "..." }) s'il existe.
function backendMessage(body: unknown): string | null {
  if (typeof body === 'object' && body !== null && 'error' in body) {
    const { error } = body as { error: unknown }
    if (typeof error === 'string' && error.length > 0) return error
  }
  return null
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const response = await send(path, options, 'application/json')
  const data = await readBody(response)
  if (response.ok) return data as T
  throw toApiError(response.status, data, options.authenticated ?? true)
}

/** Envoi de fichiers (multipart/form-data) : réponse JSON. */
export async function upload<T>(path: string, form: FormData, timeoutMs = 60_000): Promise<T> {
  const response = await send(path, { method: 'POST', body: form, timeoutMs }, 'application/json')
  const data = await readBody(response)
  if (response.ok) return data as T
  throw toApiError(response.status, data, true)
}

/** Téléchargement d'un fichier (PDF, pièce) : contenu et nom proposé par le serveur. */
export async function download(path: string): Promise<{ blob: Blob; filename: string | null }> {
  const response = await send(path, { timeoutMs: 60_000 }, '*/*')
  if (!response.ok) throw toApiError(response.status, await readBody(response), true)
  return { blob: await response.blob(), filename: filenameFrom(response.headers.get('Content-Disposition')) }
}

// Nom de fichier de l'en-tête Content-Disposition (RFC 6266 : filename*=UTF-8'' prioritaire sur filename).
export function filenameFrom(header: string | null): string | null {
  if (!header) return null
  const utf8 = /filename\*=UTF-8''([^;]+)/i.exec(header)
  if (utf8) {
    try {
      return decodeURIComponent(utf8[1])
    } catch {
      /* nom mal encodé : on essaie le nom simple */
    }
  }
  const simple = /filename="?([^";]+)"?/i.exec(header)
  return simple ? simple[1] : null
}

async function send(path: string, options: RequestOptions, accept: string): Promise<Response> {
  const { method = 'GET', body, timeoutMs = DEFAULT_TIMEOUT_MS, authenticated = true } = options

  const headers: Record<string, string> = { Accept: accept }
  const isForm = body instanceof FormData
  // FormData : le navigateur fixe lui-même Content-Type (avec la frontière multipart)
  if (body !== undefined && !isForm) headers['Content-Type'] = 'application/json'
  if (authenticated) {
    const token = tokenProvider()
    if (token) headers.Authorization = `Bearer ${token}`
  }

  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), timeoutMs)

  try {
    return await fetch(`${API_PREFIX}${path}`, {
      method,
      headers,
      body: body === undefined ? undefined : isForm ? body : JSON.stringify(body),
      signal: controller.signal,
    })
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') {
      throw new ApiError('timeout', null, MESSAGES.timeout)
    }
    throw new ApiError('network', null, MESSAGES.network)
  } finally {
    clearTimeout(timer)
  }
}

function toApiError(status: number, data: unknown, authenticated: boolean): ApiError {
  if (status === 401) {
    if (authenticated) {
      unauthorizedHandler()
      return new ApiError('unauthorized', status, MESSAGES.sessionExpired, data)
    }
    return new ApiError('unauthorized', status, backendMessage(data) ?? MESSAGES.unauthorized, data)
  }
  // 403 métier (dépôt non autorisé, liste non validée…) : le message du service est affiché ; le « Forbidden »
  // anglais par défaut de Spring ne l'est pas.
  if (status === 403) {
    const message = backendMessage(data)
    return new ApiError('forbidden', status, message && message !== 'Forbidden' ? message : MESSAGES.forbidden, data)
  }
  if (status >= 500) return new ApiError('server', status, MESSAGES.server, data)
  return new ApiError('client', status, backendMessage(data) ?? MESSAGES.client, data)
}
