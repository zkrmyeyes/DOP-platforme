import type { ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router'
import type { Role } from '../api/types'
import AccesRefuse from '../pages/AccesRefuse'
import { useAuth } from './AuthContext'

// Route protégée (S43) : sans session valide, redirection vers la connexion (puis retour à la page demandée) ;
// connecté avec un autre rôle, écran « accès refusé ». Le backend refuse de toute façon (401/403) : ce contrôle
// sert l'ergonomie, pas la sécurité.
export function RequireAuth({ roles, children }: { roles?: readonly Role[]; children: ReactNode }) {
  const { session } = useAuth()
  const location = useLocation()
  if (!session) {
    return <Navigate to="/connexion" replace state={{ from: `${location.pathname}${location.search}` }} />
  }
  if (roles && !roles.includes(session.role)) return <AccesRefuse />
  return <>{children}</>
}
