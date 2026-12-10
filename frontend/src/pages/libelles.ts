import type { Conformite, StatutEcheance, StatutListe } from '../api/types'
import type { StatusTone } from '../design-system'
import type { Cle } from '../i18n'

// Libellés (clés du catalogue de traductions, S85) et couleurs communs aux écrans, pour les statuts renvoyés par l'API.
export const STATUT_LABELS: Record<StatutEcheance, Cle> = {
  A_VENIR: 'libelles.echeance.A_VENIR',
  PROCHE: 'libelles.echeance.PROCHE',
  DEPASSEE: 'libelles.echeance.DEPASSEE',
}

export const STATUT_TONES: Record<StatutEcheance, StatusTone> = { A_VENIR: 'info', PROCHE: 'warning', DEPASSEE: 'danger' }

export const LISTE_LABELS: Record<StatutListe, Cle> = {
  BROUILLON: 'libelles.liste.BROUILLON',
  VALIDEE: 'libelles.liste.VALIDEE',
}

// S47 : situation de l'assujetti au regard de son obligation de déclaration
export const CONFORMITE_LABELS: Record<Conformite, Cle> = {
  DEPOSEE: 'libelles.conformite.DEPOSEE',
  EN_ATTENTE: 'libelles.conformite.EN_ATTENTE',
  EN_RETARD: 'libelles.conformite.EN_RETARD',
}

export const CONFORMITE_TONES: Record<Conformite, StatusTone> = { DEPOSEE: 'success', EN_ATTENTE: 'info', EN_RETARD: 'danger' }
