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

const texte = (v: number) => String(v).replace('.', ',')

export const SECTION_IMMOBILIERS: ConfigSection<BienImmobilier, DonneesBienImmobilier> = {
  intro: <p>Déclarez chaque bien immobilier (terrain, logement, local) que vous possédez, au Maroc ou à l’étranger.</p>,
  element: 'un bien immobilier',
  aucun: 'Aucun bien immobilier déclaré',
  ressource: biensImmobiliers,
  champs: [
    { nom: 'adresse', libelle: 'Adresse du bien', type: 'texte', max: 300 },
    { nom: 'superficie', libelle: 'Superficie (m²)', type: 'montant' },
    { nom: 'valeur', libelle: 'Valeur (MAD)', type: 'montant', aide: 'Valeur d’acquisition ou estimation actuelle.' },
    { nom: 'modeAcquisition', libelle: 'Mode d’acquisition', type: 'choix', options: MODE_ACQUISITION_LABELS },
  ],
  colonnes: [
    { titre: 'Adresse', valeur: (b) => b.adresse },
    { titre: 'Superficie', valeur: (b) => `${texte(b.superficie)} m²` },
    { titre: 'Valeur', valeur: (b) => montant(b.valeur) },
    { titre: 'Acquisition', valeur: (b) => MODE_ACQUISITION_LABELS[b.modeAcquisition] },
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
  intro: <p>Véhicules, comptes et placements, valeurs mobilières, bijoux et objets de valeur.</p>,
  element: 'un bien mobilier',
  aucun: 'Aucun bien mobilier déclaré',
  ressource: biensMobiliers,
  champs: [
    { nom: 'categorie', libelle: 'Nature du bien', type: 'choix', options: CATEGORIE_MOBILIER_LABELS },
    { nom: 'designation', libelle: 'Désignation', type: 'texte', max: 300, aide: 'Par exemple : voiture Dacia Logan 2021.' },
    { nom: 'valeurEstimee', libelle: 'Valeur estimée (MAD)', type: 'montant' },
  ],
  colonnes: [
    { titre: 'Nature', valeur: (b) => CATEGORIE_MOBILIER_LABELS[b.categorie] },
    { titre: 'Désignation', valeur: (b) => b.designation },
    { titre: 'Valeur estimée', valeur: (b) => montant(b.valeurEstimee) },
  ],
  versDonnees: (v) => ({
    categorie: v.categorie as CategorieBienMobilier,
    designation: v.designation.trim(),
    valeurEstimee: nombre(v.valeurEstimee),
  }),
  depuisElement: (b) => ({ categorie: b.categorie, designation: b.designation, valeurEstimee: texte(b.valeurEstimee) }),
  libelleTotal: 'Total des biens mobiliers',
}

export const SECTION_REVENUS: ConfigSection<Revenu, DonneesRevenu> = {
  intro: <p>Revenus perçus pendant l’année précédant la déclaration (montants annuels).</p>,
  element: 'un revenu',
  aucun: 'Aucun revenu déclaré',
  ressource: revenus,
  champs: [
    { nom: 'categorie', libelle: 'Nature du revenu', type: 'choix', options: CATEGORIE_REVENU_LABELS },
    { nom: 'source', libelle: 'Source', type: 'texte', max: 300, aide: 'Organisme payeur, locataire, société…' },
    { nom: 'montantAnnuel', libelle: 'Montant annuel (MAD)', type: 'montant' },
  ],
  colonnes: [
    { titre: 'Nature', valeur: (r) => CATEGORIE_REVENU_LABELS[r.categorie] },
    { titre: 'Source', valeur: (r) => r.source },
    { titre: 'Montant annuel', valeur: (r) => montant(r.montantAnnuel) },
  ],
  versDonnees: (v) => ({
    categorie: v.categorie as CategorieRevenu,
    source: v.source.trim(),
    montantAnnuel: nombre(v.montantAnnuel),
  }),
  depuisElement: (r) => ({ categorie: r.categorie, source: r.source, montantAnnuel: texte(r.montantAnnuel) }),
  libelleTotal: 'Total des revenus',
}

export const SECTION_FAMILLE: ConfigSection<Beneficiaire, DonneesBeneficiaire> = {
  intro: <p>Votre conjoint et vos enfants mineurs, dont les biens sont déclarés avec les vôtres.</p>,
  element: 'un membre de la famille',
  aucun: 'Aucun conjoint ni enfant mineur déclaré',
  ressource: beneficiaires,
  champs: [
    { nom: 'lienParente', libelle: 'Lien de parenté', type: 'choix', options: LIEN_PARENTE_LABELS },
    { nom: 'nom', libelle: 'Nom', type: 'texte', max: 100 },
    { nom: 'prenom', libelle: 'Prénom', type: 'texte', max: 100 },
    { nom: 'dateNaissance', libelle: 'Date de naissance', type: 'date-passee' },
  ],
  colonnes: [
    { titre: 'Lien', valeur: (b) => LIEN_PARENTE_LABELS[b.lienParente] },
    { titre: 'Nom', valeur: (b) => `${b.nom} ${b.prenom}` },
    { titre: 'Né(e) le', valeur: (b) => formatDate(b.dateNaissance) },
  ],
  versDonnees: (v) => ({
    lienParente: v.lienParente as LienParente,
    nom: v.nom.trim(),
    prenom: v.prenom.trim(),
    dateNaissance: v.dateNaissance,
  }),
  depuisElement: (b) => ({ lienParente: b.lienParente, nom: b.nom, prenom: b.prenom, dateNaissance: b.dateNaissance }),
}
