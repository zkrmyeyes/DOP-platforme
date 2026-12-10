import { texte } from '../i18n'
import type { Cle } from '../i18n'

// Catégories d'erreurs que les écrans peuvent distinguer sans connaître HTTP.
export type ApiErrorKind =
  | 'network' // serveur injoignable
  | 'timeout' // pas de réponse dans le délai
  | 'unauthorized' // 401
  | 'forbidden' // 403
  | 'server' // 5xx
  | 'client' // autres 4xx (données invalides, conflit, etc.)

export class ApiError extends Error {
  readonly kind: ApiErrorKind
  /** Code HTTP, ou null pour une erreur réseau / timeout. */
  readonly status: number | null
  /** Corps JSON de la réponse d'erreur, s'il y en avait un. */
  readonly body: unknown

  constructor(kind: ApiErrorKind, status: number | null, message: string, body: unknown = null) {
    super(message)
    this.name = 'ApiError'
    this.kind = kind
    this.status = status
    this.body = body
  }
}

// Messages par défaut, dans la langue affichée (catalogue de traductions, S85) : chaque lecture de MESSAGES.x
// renvoie le texte du moment. Un message renvoyé par le backend (champ "error") est utilisé en priorité pour les
// erreurs 4xx : il est plus précis.
const CLES_MESSAGES = {
  network: 'erreursApi.reseau',
  timeout: 'erreursApi.delai',
  sessionExpired: 'erreursApi.sessionExpiree',
  unauthorized: 'erreursApi.nonAutorise',
  forbidden: 'erreursApi.interdit',
  server: 'erreursApi.serveur',
  client: 'erreursApi.client',
} as const satisfies Record<string, Cle>

export type MessageApi = keyof typeof CLES_MESSAGES

export const MESSAGES = {} as { readonly [K in MessageApi]: string }
for (const [nom, cle] of Object.entries(CLES_MESSAGES)) {
  Object.defineProperty(MESSAGES, nom, { get: () => texte(cle), enumerable: true })
}
