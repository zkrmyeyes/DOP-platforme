import type {
  CategorieBienMobilier,
  CategorieRevenu,
  LienParente,
  ModeAcquisition,
  StatutDeclaration,
  TypeDeclaration,
} from '../../api/types'

export const TYPE_LABELS: Record<TypeDeclaration, string> = {
  INITIALE: 'Déclaration initiale',
  RENOUVELLEMENT: 'Renouvellement',
  CESSATION: 'Cessation de fonctions',
}

export const STATUT_DECLARATION_LABELS: Record<StatutDeclaration, string> = { BROUILLON: 'Brouillon', SOUMISE: 'Déposée' }

export const MODE_ACQUISITION_LABELS: Record<ModeAcquisition, string> = {
  ACHAT: 'Achat',
  HERITAGE: 'Héritage',
  DONATION: 'Donation',
  ECHANGE: 'Échange',
  AUTRE: 'Autre',
}

export const CATEGORIE_MOBILIER_LABELS: Record<CategorieBienMobilier, string> = {
  VEHICULE: 'Véhicule',
  VALEURS_MOBILIERES: 'Valeurs mobilières (actions, obligations, parts)',
  COMPTE_BANCAIRE: 'Compte bancaire ou épargne',
  BIJOUX_OBJETS_PRECIEUX: 'Bijoux, œuvres et objets précieux',
  MOBILIER: 'Mobilier de valeur',
  AUTRE: 'Autre',
}

export const CATEGORIE_REVENU_LABELS: Record<CategorieRevenu, string> = {
  TRAITEMENT_SALAIRE: 'Traitement, salaire, primes',
  PENSION_RETRAITE: 'Pension, retraite, rente',
  REVENU_FONCIER: 'Revenus fonciers (loyers)',
  REVENU_CAPITAUX_MOBILIERS: 'Revenus de capitaux mobiliers',
  ACTIVITE_PROFESSIONNELLE: 'Activité professionnelle',
  AUTRE: 'Autre',
}

export const LIEN_PARENTE_LABELS: Record<LienParente, string> = { CONJOINT: 'Conjoint', ENFANT_MINEUR: 'Enfant mineur' }
