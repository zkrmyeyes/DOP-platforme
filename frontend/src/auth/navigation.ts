import type { Role } from '../api/types'
import type { NavLink } from '../design-system'
import type { Cle, Traduire } from '../i18n'
import type { Session } from './AuthContext'

// Menus selon le rôle (S43). Chaque entrée pointe vers une page dont la route exige ce rôle (voir App.tsx).
interface Entree {
  path: string
  label: Cle
}

const ESPACES: Record<Role, Entree[]> = {
  DECLARANT: [
    { path: '/espace-declarant', label: 'navigation.espaceDeclarant' },
    { path: '/declarations', label: 'navigation.declarations' },
  ],
  AUTORITE_TUTELLE: [
    { path: '/assujettis', label: 'navigation.assujettis' },
    { path: '/tableau-de-bord', label: 'navigation.tableauDeBord' },
  ],
  MAGISTRAT: [
    { path: '/dossiers', label: 'navigation.dossiers' },
    { path: '/tableau-de-bord', label: 'navigation.tableauDeBord' },
  ],
  ADMIN: [
    { path: '/comptes', label: 'navigation.comptes' },
    { path: '/journal-audit', label: 'navigation.journal' },
  ],
}

/** Page d'accueil de chaque rôle, après la connexion ou depuis l'écran « accès refusé ». */
export function accueilDuRole(role: Role): string {
  return ESPACES[role][0]?.path ?? '/'
}

/** Liens de la navigation principale : accueil, puis les espaces du rôle, ou « Connexion » sans session. */
export function liensNavigation(session: Session | null, t: Traduire): NavLink[] {
  const accueil = { href: '#/', label: t('navigation.accueil') }
  if (!session) return [accueil, { href: '#/connexion', label: t('navigation.connexion') }]
  return [accueil, ...ESPACES[session.role].map((e) => ({ href: `#${e.path}`, label: t(e.label) }))]
}
