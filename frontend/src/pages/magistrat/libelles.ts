import type {
  Correspondance,
  FacteurRisque,
  NiveauRisque,
  SourceAdministration,
  StatutDossier,
  StatutEcart,
  TypeEcart,
} from '../../api/types'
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

// S31 à S33 : administrations interrogées, nature et qualification des écarts du rapprochement.
export const SOURCE_LABELS: Record<SourceAdministration, Cle> = {
  DGI: 'libelles.sourceAdministration.DGI',
  ANCFCC: 'libelles.sourceAdministration.ANCFCC',
  NARSA: 'libelles.sourceAdministration.NARSA',
}

export const TYPE_ECART_LABELS: Record<TypeEcart, Cle> = {
  BIEN_IMMOBILIER_NON_DECLARE: 'libelles.typeEcart.BIEN_IMMOBILIER_NON_DECLARE',
  VEHICULE_NON_DECLARE: 'libelles.typeEcart.VEHICULE_NON_DECLARE',
  REVENUS_SOUS_DECLARES: 'libelles.typeEcart.REVENUS_SOUS_DECLARES',
}

export const CORRESPONDANCE_LABELS: Record<Correspondance, Cle> = {
  CIN: 'libelles.correspondance.CIN',
  NOM: 'libelles.correspondance.NOM',
}

export const STATUT_ECART_LABELS: Record<StatutEcart, Cle> = {
  A_EXAMINER: 'libelles.statutEcart.A_EXAMINER',
  FAUX_POSITIF: 'libelles.statutEcart.FAUX_POSITIF',
  CONFIRME: 'libelles.statutEcart.CONFIRME',
}

export const STATUT_ECART_TONES: Record<StatutEcart, StatusTone> = {
  A_EXAMINER: 'warning',
  FAUX_POSITIF: 'neutral',
  CONFIRME: 'danger',
}

// S34 à S36 : niveau du score de risque et indicateurs qui l'expliquent (libellé, puis valeur de la déclaration).
export const NIVEAU_RISQUE_LABELS: Record<NiveauRisque, Cle> = {
  FAIBLE: 'libelles.niveauRisque.FAIBLE',
  MOYEN: 'libelles.niveauRisque.MOYEN',
  ELEVE: 'libelles.niveauRisque.ELEVE',
}

export const NIVEAU_RISQUE_TONES: Record<NiveauRisque, StatusTone> = {
  FAIBLE: 'success',
  MOYEN: 'warning',
  ELEVE: 'danger',
}

export const FACTEUR_RISQUE_LABELS: Record<FacteurRisque, Cle> = {
  ECARTS_IMMOBILIERS: 'libelles.facteurRisque.ECARTS_IMMOBILIERS',
  ECARTS_VEHICULES: 'libelles.facteurRisque.ECARTS_VEHICULES',
  ECARTS_REVENUS: 'libelles.facteurRisque.ECARTS_REVENUS',
  ECARTS_PAR_NOM: 'libelles.facteurRisque.ECARTS_PAR_NOM',
  PATRIMOINE_SUR_REVENUS: 'libelles.facteurRisque.PATRIMOINE_SUR_REVENUS',
  PROGRESSION_PATRIMOINE: 'libelles.facteurRisque.PROGRESSION_PATRIMOINE',
  DEPOT_HORS_DELAI: 'libelles.facteurRisque.DEPOT_HORS_DELAI',
}

export const FACTEUR_RISQUE_VALEURS: Record<FacteurRisque, Cle> = {
  ECARTS_IMMOBILIERS: 'risque.valeur.ECARTS_IMMOBILIERS',
  ECARTS_VEHICULES: 'risque.valeur.ECARTS_VEHICULES',
  ECARTS_REVENUS: 'risque.valeur.ECARTS_REVENUS',
  ECARTS_PAR_NOM: 'risque.valeur.ECARTS_PAR_NOM',
  PATRIMOINE_SUR_REVENUS: 'risque.valeur.PATRIMOINE_SUR_REVENUS',
  PROGRESSION_PATRIMOINE: 'risque.valeur.PROGRESSION_PATRIMOINE',
  DEPOT_HORS_DELAI: 'risque.valeur.DEPOT_HORS_DELAI',
}
