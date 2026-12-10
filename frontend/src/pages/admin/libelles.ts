import type { Ressort, Role } from '../../api/types'
import type { Cle } from '../../i18n'
import { ROLE_LABELS } from '../../auth/roles'

export { ROLE_LABELS } from '../../auth/roles'

// Mêmes codes et libellés que l'énumération Ressort des services (claim « ressort » du JWT).
export const RESSORT_LABELS: Record<Ressort, Cle> = {
  COUR_DES_COMPTES: 'libelles.ressort.COUR_DES_COMPTES',
  CRC_RABAT: 'libelles.ressort.CRC_RABAT',
  CRC_CASABLANCA: 'libelles.ressort.CRC_CASABLANCA',
  CRC_FES: 'libelles.ressort.CRC_FES',
  CRC_MARRAKECH: 'libelles.ressort.CRC_MARRAKECH',
}

export const ROLES = Object.keys(ROLE_LABELS) as Role[]
export const RESSORTS = Object.keys(RESSORT_LABELS) as Ressort[]

/** MFA obligatoire pour ces rôles (S64) : l'écran signale un enrôlement en attente. */
export const ROLES_MFA_OBLIGATOIRE: readonly Role[] = ['MAGISTRAT', 'ADMIN']
