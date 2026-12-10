import type { StatutDossier } from '../../api/types'
import type { StatusTone } from '../../design-system'

export const STATUT_DOSSIER_LABELS: Record<StatutDossier, string> = {
  OUVERT: 'À examiner',
  EN_EXAMEN: 'En examen',
  OBSERVATION_EMISE: 'Observation en attente de réponse',
  REPONSE_RECUE: 'Réponse reçue',
  MISE_EN_DEMEURE: 'Mise en demeure',
  TRANSMIS_PARQUET: 'Transmis au parquet',
  CLOTURE: 'Clôturé',
}

export const STATUT_DOSSIER_TONES: Record<StatutDossier, StatusTone> = {
  OUVERT: 'info',
  EN_EXAMEN: 'info',
  OBSERVATION_EMISE: 'warning',
  REPONSE_RECUE: 'success',
  MISE_EN_DEMEURE: 'danger',
  TRANSMIS_PARQUET: 'danger',
  CLOTURE: 'neutral',
}
