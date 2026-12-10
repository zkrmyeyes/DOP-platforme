import type { Role } from '../api/types'

const ROLES: readonly Role[] = ['DECLARANT', 'MAGISTRAT', 'AUTORITE_TUTELLE', 'ADMIN']

// Contenu utile du jeton d'accès émis par auth-service. Le front ne vérifie pas la signature (il n'a pas la clé,
// et n'en a pas besoin) : chaque service vérifie le jeton à chaque appel. Ces informations servent uniquement à
// adapter l'affichage (nom, menus selon le rôle).
export interface JwtClaims {
  email: string
  role: Role
  ressort: string | null
  /** Expiration (millisecondes depuis l'époque), ou null si absente. */
  expiresAt: number | null
}

function base64UrlDecode(segment: string): string {
  const base64 = segment.replace(/-/g, '+').replace(/_/g, '/')
  const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4)
  const binary = atob(padded)
  const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0))
  return new TextDecoder().decode(bytes)
}

function isRole(value: unknown): value is Role {
  return typeof value === 'string' && (ROLES as readonly string[]).includes(value)
}

/** Lit les claims d'un jeton d'accès. null si le jeton est mal formé ou n'est pas un jeton d'accès. */
export function readAccessToken(token: string): JwtClaims | null {
  const parts = token.split('.')
  if (parts.length !== 3) return null
  let payload: Record<string, unknown>
  try {
    payload = JSON.parse(base64UrlDecode(parts[1])) as Record<string, unknown>
  } catch {
    return null
  }
  // Un jeton intermédiaire (défi MFA, enrôlement) porte un claim "purpose" et aucun rôle : ce n'est pas un accès.
  if (payload.purpose !== undefined) return null
  const { sub, role, ressort, exp } = payload
  if (typeof sub !== 'string' || sub.length === 0 || !isRole(role)) return null
  return {
    email: sub,
    role,
    ressort: typeof ressort === 'string' ? ressort : null,
    expiresAt: typeof exp === 'number' ? exp * 1000 : null,
  }
}
