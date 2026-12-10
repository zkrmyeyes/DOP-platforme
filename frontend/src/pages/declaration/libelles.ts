import type {
  CategorieBienMobilier,
  CategorieRevenu,
  LienParente,
  ModeAcquisition,
  StatutDeclaration,
  TypeDeclaration,
} from '../../api/types'
import type { Cle } from '../../i18n'

// Libellés des énumérations de la déclaration : clés du catalogue de traductions (S85), traduites à l'affichage.
export const TYPE_LABELS: Record<TypeDeclaration, Cle> = {
  INITIALE: 'libelles.typeDeclaration.INITIALE',
  RENOUVELLEMENT: 'libelles.typeDeclaration.RENOUVELLEMENT',
  CESSATION: 'libelles.typeDeclaration.CESSATION',
}

export const STATUT_DECLARATION_LABELS: Record<StatutDeclaration, Cle> = {
  BROUILLON: 'libelles.statutDeclaration.BROUILLON',
  SOUMISE: 'libelles.statutDeclaration.SOUMISE',
}

export const MODE_ACQUISITION_LABELS: Record<ModeAcquisition, Cle> = {
  ACHAT: 'libelles.modeAcquisition.ACHAT',
  HERITAGE: 'libelles.modeAcquisition.HERITAGE',
  DONATION: 'libelles.modeAcquisition.DONATION',
  ECHANGE: 'libelles.modeAcquisition.ECHANGE',
  AUTRE: 'libelles.modeAcquisition.AUTRE',
}

export const CATEGORIE_MOBILIER_LABELS: Record<CategorieBienMobilier, Cle> = {
  VEHICULE: 'libelles.categorieMobilier.VEHICULE',
  VALEURS_MOBILIERES: 'libelles.categorieMobilier.VALEURS_MOBILIERES',
  COMPTE_BANCAIRE: 'libelles.categorieMobilier.COMPTE_BANCAIRE',
  BIJOUX_OBJETS_PRECIEUX: 'libelles.categorieMobilier.BIJOUX_OBJETS_PRECIEUX',
  MOBILIER: 'libelles.categorieMobilier.MOBILIER',
  AUTRE: 'libelles.categorieMobilier.AUTRE',
}

export const CATEGORIE_REVENU_LABELS: Record<CategorieRevenu, Cle> = {
  TRAITEMENT_SALAIRE: 'libelles.categorieRevenu.TRAITEMENT_SALAIRE',
  PENSION_RETRAITE: 'libelles.categorieRevenu.PENSION_RETRAITE',
  REVENU_FONCIER: 'libelles.categorieRevenu.REVENU_FONCIER',
  REVENU_CAPITAUX_MOBILIERS: 'libelles.categorieRevenu.REVENU_CAPITAUX_MOBILIERS',
  ACTIVITE_PROFESSIONNELLE: 'libelles.categorieRevenu.ACTIVITE_PROFESSIONNELLE',
  AUTRE: 'libelles.categorieRevenu.AUTRE',
}

export const LIEN_PARENTE_LABELS: Record<LienParente, Cle> = {
  CONJOINT: 'libelles.lienParente.CONJOINT',
  ENFANT_MINEUR: 'libelles.lienParente.ENFANT_MINEUR',
}
