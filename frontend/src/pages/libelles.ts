import type { Conformite, StatutEcheance, StatutListe } from '../api/types'
import type { StatusTone } from '../design-system'

// Libellés et couleurs communs aux écrans (statuts renvoyés par l'API).
export const STATUT_LABELS: Record<StatutEcheance, string> = {
  A_VENIR: 'À venir',
  PROCHE: 'Échéance proche',
  DEPASSEE: 'Échéance dépassée',
}

export const STATUT_TONES: Record<StatutEcheance, StatusTone> = { A_VENIR: 'info', PROCHE: 'warning', DEPASSEE: 'danger' }

export const LISTE_LABELS: Record<StatutListe, string> = { BROUILLON: 'Liste en brouillon', VALIDEE: 'Liste validée' }

// S47 : situation de l'assujetti au regard de son obligation de déclaration
export const CONFORMITE_LABELS: Record<Conformite, string> = {
  DEPOSEE: 'Déclaration déposée',
  EN_ATTENTE: 'En attente',
  EN_RETARD: 'En retard',
}

export const CONFORMITE_TONES: Record<Conformite, StatusTone> = { DEPOSEE: 'success', EN_ATTENTE: 'info', EN_RETARD: 'danger' }
