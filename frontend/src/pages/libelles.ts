import type { StatutEcheance, StatutListe } from '../api/types'
import type { StatusTone } from '../design-system'

// Libellés et couleurs communs aux écrans (statuts renvoyés par l'API).
export const STATUT_LABELS: Record<StatutEcheance, string> = {
  A_VENIR: 'À venir',
  PROCHE: 'Échéance proche',
  DEPASSEE: 'Échéance dépassée',
}

export const STATUT_TONES: Record<StatutEcheance, StatusTone> = { A_VENIR: 'info', PROCHE: 'warning', DEPASSEE: 'danger' }

export const LISTE_LABELS: Record<StatutListe, string> = { BROUILLON: 'Liste en brouillon', VALIDEE: 'Liste validée' }
