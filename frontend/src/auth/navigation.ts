import type { Role } from '../api/types'
import type { NavLink } from '../design-system'
import type { StringKey } from '../i18n'
import type { Session } from './AuthContext'

// Menus selon le rôle (S43). Chaque entrée pointe vers une page dont la route exige ce rôle (voir App.tsx).
interface Entree {
  path: string
  label: StringKey
}

const ESPACES: Record<Role, Entree[]> = {
  DECLARANT: [
    { path: '/espace-declarant', label: 'navDeclarant' },
    { path: '/declarations', label: 'navDeclarations' },
  ],
  AUTORITE_TUTELLE: [
    { path: '/assujettis', label: 'navAssujettis' },
    { path: '/tableau-de-bord', label: 'navTableauDeBord' },
  ],
  MAGISTRAT: [
    { path: '/dossiers', label: 'navDossiers' },
    { path: '/tableau-de-bord', label: 'navTableauDeBord' },
  ],
  ADMIN: [
    { path: '/comptes', label: 'navComptes' },
    { path: '/journal-audit', label: 'navJournal' },
  ],
}

/** Page d'accueil de chaque rôle, après la connexion ou depuis l'écran « accès refusé ». */
export function accueilDuRole(role: Role): string {
  return ESPACES[role][0]?.path ?? '/'
}

/** Liens de la navigation principale : accueil, puis les espaces du rôle, ou « Connexion » sans session. */
export function liensNavigation(session: Session | null, t: (key: StringKey) => string): NavLink[] {
  const accueil = { href: '#/', label: t('navHome') }
  if (!session) return [accueil, { href: '#/connexion', label: t('navLogin') }]
  return [accueil, ...ESPACES[session.role].map((e) => ({ href: `#${e.path}`, label: t(e.label) }))]
}
