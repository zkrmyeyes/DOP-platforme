import type { StatutDossier } from '../../api/types'
import type { StatusTone } from '../../design-system'
import type { Cle } from '../../i18n'

// Libellés (clés du catalogue de traductions, S85) et couleurs des statuts d'un dossier de contrôle.
export const STATUT_DOSSIER_LABELS: Record<StatutDossier, Cle> = {
  OUVERT: 'libelles.statutDossier.OUVERT',
  EN_EXAMEN: 'libelles.statutDossier.EN_EXAMEN',
  OBSERVATION_EMISE: 'libelles.statutDossier.OBSERVATION_EMISE',
  REPONSE_RECUE: 'libelles.statutDossier.REPONSE_RECUE',
  MISE_EN_DEMEURE: 'libelles.statutDossier.MISE_EN_DEMEURE',
  TRANSMIS_PARQUET: 'libelles.statutDossier.TRANSMIS_PARQUET',
  CLOTURE: 'libelles.statutDossier.CLOTURE',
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
