import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { setTokenProvider, setUnauthorizedHandler } from '../api/client'
import { MESSAGES } from '../api/errors'
import type { Role } from '../api/types'
import { readAccessToken } from './jwt'

// Session (S42) : le jeton d'accès vit uniquement en mémoire (état React), jamais dans localStorage,
// sessionStorage ou un cookie. Fermer l'onglet ou recharger la page déconnecte : c'est voulu.
export interface Session {
  email: string
  role: Role
  ressort: string | null
  /** Fin de validité (millisecondes depuis l'époque), d'après expiresIn de la connexion. */
  expiresAt: number
}

interface AuthValue {
  session: Session | null
  /** Message à afficher après une déconnexion automatique (session expirée), sinon null. */
  notice: string | null
  /** Ouvre la session avec le jeton d'accès reçu. Renvoie la session, ou lève une erreur si le jeton est invalide. */
  signIn: (accessToken: string, expiresInSeconds?: number) => Session
  signOut: (reason?: 'logout' | 'expired') => void
  clearNotice: () => void
}

const DEFAULT_TTL_SECONDS = 15 * 60
const AuthContext = createContext<AuthValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const tokenRef = useRef<string | null>(null)

  const signOut = useCallback((reason: 'logout' | 'expired' = 'logout') => {
    const hadSession = tokenRef.current !== null
    tokenRef.current = null
    setSession(null)
    setNotice(reason === 'expired' && hadSession ? MESSAGES.sessionExpired : null)
  }, [])

  const signIn = useCallback((accessToken: string, expiresInSeconds?: number) => {
    const claims = readAccessToken(accessToken)
    if (!claims) throw new Error("Jeton d'accès invalide")
    // La durée annoncée par le serveur (expiresIn) ne dépend pas de l'horloge du poste ; à défaut, le claim exp.
    const expiresAt =
      expiresInSeconds !== undefined
        ? Date.now() + expiresInSeconds * 1000
        : (claims.expiresAt ?? Date.now() + DEFAULT_TTL_SECONDS * 1000)
    const next: Session = { email: claims.email, role: claims.role, ressort: claims.ressort, expiresAt }
    tokenRef.current = accessToken
    setSession(next)
    setNotice(null)
    return next
  }, [])

  // Le client HTTP lit le jeton ici ; un 401 sur une requête authentifiée vaut session expirée.
  useEffect(() => {
    setTokenProvider(() => tokenRef.current)
    setUnauthorizedHandler(() => signOut('expired'))
    return () => {
      setTokenProvider(() => null)
      setUnauthorizedHandler(() => {})
    }
  }, [signOut])

  // Déconnexion automatique à l'expiration du jeton (15 min) ; un jeton déjà expiré (onglet resté en veille) est
  // retiré tout de suite, au tour suivant de la boucle d'événements.
  useEffect(() => {
    if (!session) return undefined
    const timer = window.setTimeout(() => signOut('expired'), Math.max(0, session.expiresAt - Date.now()))
    return () => window.clearTimeout(timer)
  }, [session, signOut])

  const clearNotice = useCallback(() => setNotice(null), [])
  const value = useMemo(
    () => ({ session, notice, signIn, signOut, clearNotice }),
    [session, notice, signIn, signOut, clearNotice],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthValue {
  const value = useContext(AuthContext)
  if (!value) throw new Error('useAuth doit être utilisé dans un AuthProvider')
  return value
}
