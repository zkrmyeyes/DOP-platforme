import {
  beneficiaires,
  biensImmobiliers,
  biensMobiliers,
  revenus,
} from '../../api/endpoints'
import type { DonneesBeneficiaire, DonneesBienImmobilier, DonneesBienMobilier, DonneesRevenu } from '../../api/endpoints'
import type {
  Beneficiaire,
  BienImmobilier,
  BienMobilier,
  CategorieBienMobilier,
  CategorieRevenu,
  LienParente,
  ModeAcquisition,
  Revenu,
} from '../../api/types'
import { formatDate } from '../../format'
import { montant } from '../../utils/fichiers'
import {
  CATEGORIE_MOBILIER_LABELS,
  CATEGORIE_REVENU_LABELS,
  LIEN_PARENTE_LABELS,
  MODE_ACQUISITION_LABELS,
} from './libelles'
import { nombre } from './SectionElements'
import type { ConfigSection } from './SectionElements'

// Configuration des quatre sections « liste » du formulaire (S44) : champs, colonnes et conversion vers l'API.
// Les textes sont des clés du catalogue de traductions (S85), traduites par SectionElements à l'affichage.

const texte = (v: number) => String(v).replace('.', ',')

export const SECTION_IMMOBILIERS: ConfigSection<BienImmobilier, DonneesBienImmobilier> = {
  intro: 'sectionsDeclaration.introImmobiliers',
  element: 'sectionsDeclaration.unBienImmobilier',
  aucun: 'sectionsDeclaration.aucunBienImmobilier',
  ressource: biensImmobiliers,
  champs: [
    { nom: 'adresse', libelle: 'sectionsDeclaration.adresseDuBien', type: 'texte', max: 300 },
    { nom: 'superficie', libelle: 'sectionsDeclaration.superficieM2', type: 'montant' },
    { nom: 'valeur', libelle: 'sectionsDeclaration.valeurMad', type: 'montant', aide: 'sectionsDeclaration.valeurAide' },
    { nom: 'modeAcquisition', libelle: 'sectionsDeclaration.modeAcquisition', type: 'choix', options: MODE_ACQUISITION_LABELS },
  ],
  colonnes: [
    { titre: 'sectionsDeclaration.colonneAdresse', valeur: (b) => b.adresse },
    { titre: 'sectionsDeclaration.colonneSuperficie', valeur: (b, t) => t('sectionsDeclaration.superficie', { valeur: texte(b.superficie) }) },
    { titre: 'sectionsDeclaration.colonneValeur', valeur: (b) => montant(b.valeur) },
    { titre: 'sectionsDeclaration.colonneAcquisition', valeur: (b, t) => t(MODE_ACQUISITION_LABELS[b.modeAcquisition]) },
  ],
  versDonnees: (v) => ({
    adresse: v.adresse.trim(),
    superficie: nombre(v.superficie),
    valeur: nombre(v.valeur),
    modeAcquisition: v.modeAcquisition as ModeAcquisition,
  }),
  depuisElement: (b) => ({
    adresse: b.adresse,
    superficie: texte(b.superficie),
    valeur: texte(b.valeur),
    modeAcquisition: b.modeAcquisition,
  }),
}

export const SECTION_MOBILIERS: ConfigSection<BienMobilier, DonneesBienMobilier> = {
  intro: 'sectionsDeclaration.introMobiliers',
  element: 'sectionsDeclaration.unBienMobilier',
  aucun: 'sectionsDeclaration.aucunBienMobilier',
  ressource: biensMobiliers,
  champs: [
    { nom: 'categorie', libelle: 'sectionsDeclaration.natureDuBien', type: 'choix', options: CATEGORIE_MOBILIER_LABELS },
    { nom: 'designation', libelle: 'sectionsDeclaration.designation', type: 'texte', max: 300, aide: 'sectionsDeclaration.designationAide' },
    { nom: 'valeurEstimee', libelle: 'sectionsDeclaration.valeurEstimeeMad', type: 'montant' },
  ],
  colonnes: [
    { titre: 'sectionsDeclaration.colonneNature', valeur: (b, t) => t(CATEGORIE_MOBILIER_LABELS[b.categorie]) },
    { titre: 'sectionsDeclaration.colonneDesignation', valeur: (b) => b.designation },
    { titre: 'sectionsDeclaration.colonneValeurEstimee', valeur: (b) => montant(b.valeurEstimee) },
  ],
  versDonnees: (v) => ({
    categorie: v.categorie as CategorieBienMobilier,
    designation: v.designation.trim(),
    valeurEstimee: nombre(v.valeurEstimee),
  }),
  depuisElement: (b) => ({ categorie: b.categorie, designation: b.designation, valeurEstimee: texte(b.valeurEstimee) }),
  libelleTotal: 'sectionsDeclaration.totalMobiliers',
}

export const SECTION_REVENUS: ConfigSection<Revenu, DonneesRevenu> = {
  intro: 'sectionsDeclaration.introRevenus',
  element: 'sectionsDeclaration.unRevenu',
  aucun: 'sectionsDeclaration.aucunRevenu',
  ressource: revenus,
  champs: [
    { nom: 'categorie', libelle: 'sectionsDeclaration.natureDuRevenu', type: 'choix', options: CATEGORIE_REVENU_LABELS },
    { nom: 'source', libelle: 'sectionsDeclaration.source', type: 'texte', max: 300, aide: 'sectionsDeclaration.sourceAide' },
    { nom: 'montantAnnuel', libelle: 'sectionsDeclaration.montantAnnuelMad', type: 'montant' },
  ],
  colonnes: [
    { titre: 'sectionsDeclaration.colonneNature', valeur: (r, t) => t(CATEGORIE_REVENU_LABELS[r.categorie]) },
    { titre: 'sectionsDeclaration.colonneSource', valeur: (r) => r.source },
    { titre: 'sectionsDeclaration.colonneMontantAnnuel', valeur: (r) => montant(r.montantAnnuel) },
  ],
  versDonnees: (v) => ({
    categorie: v.categorie as CategorieRevenu,
    source: v.source.trim(),
    montantAnnuel: nombre(v.montantAnnuel),
  }),
  depuisElement: (r) => ({ categorie: r.categorie, source: r.source, montantAnnuel: texte(r.montantAnnuel) }),
  libelleTotal: 'sectionsDeclaration.totalRevenus',
}

export const SECTION_FAMILLE: ConfigSection<Beneficiaire, DonneesBeneficiaire> = {
  intro: 'sectionsDeclaration.introFamille',
  element: 'sectionsDeclaration.unMembre',
  aucun: 'sectionsDeclaration.aucunMembre',
  ressource: beneficiaires,
  champs: [
    { nom: 'lienParente', libelle: 'sectionsDeclaration.lienDeParente', type: 'choix', options: LIEN_PARENTE_LABELS },
    { nom: 'nom', libelle: 'sectionsDeclaration.nom', type: 'texte', max: 100 },
    { nom: 'prenom', libelle: 'sectionsDeclaration.prenom', type: 'texte', max: 100 },
    { nom: 'dateNaissance', libelle: 'sectionsDeclaration.dateDeNaissance', type: 'date-passee' },
  ],
  colonnes: [
    { titre: 'sectionsDeclaration.colonneLien', valeur: (b, t) => t(LIEN_PARENTE_LABELS[b.lienParente]) },
    { titre: 'sectionsDeclaration.colonneNom', valeur: (b) => `${b.nom} ${b.prenom}` },
    { titre: 'sectionsDeclaration.colonneNeLe', valeur: (b) => formatDate(b.dateNaissance) },
  ],
  versDonnees: (v) => ({
    lienParente: v.lienParente as LienParente,
    nom: v.nom.trim(),
    prenom: v.prenom.trim(),
    dateNaissance: v.dateNaissance,
  }),
  depuisElement: (b) => ({ lienParente: b.lienParente, nom: b.nom, prenom: b.prenom, dateNaissance: b.dateNaissance }),
}
