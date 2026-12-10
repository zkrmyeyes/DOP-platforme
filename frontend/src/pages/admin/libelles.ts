import type { Ressort, Role } from '../../api/types'

export const ROLE_LABELS: Record<Role, string> = {
  DECLARANT: 'Déclarant',
  MAGISTRAT: 'Magistrat',
  AUTORITE_TUTELLE: 'Autorité de tutelle',
  ADMIN: 'Administrateur',
}

// Mêmes codes et libellés que l'énumération Ressort des services (claim « ressort » du JWT).
export const RESSORT_LABELS: Record<Ressort, string> = {
  COUR_DES_COMPTES: 'Cour des comptes',
  CRC_RABAT: 'Cour régionale des comptes de Rabat',
  CRC_CASABLANCA: 'Cour régionale des comptes de Casablanca',
  CRC_FES: 'Cour régionale des comptes de Fès',
  CRC_MARRAKECH: 'Cour régionale des comptes de Marrakech',
}

export const ROLES = Object.keys(ROLE_LABELS) as Role[]
export const RESSORTS = Object.keys(RESSORT_LABELS) as Ressort[]

/** MFA obligatoire pour ces rôles (S64) : l'écran signale un enrôlement en attente. */
export const ROLES_MFA_OBLIGATOIRE: readonly Role[] = ['MAGISTRAT', 'ADMIN']
