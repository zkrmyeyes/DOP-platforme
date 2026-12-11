// Types alignés sur les contrats du backend (auth-service, assujettis-service).
// Les dates (LocalDate / Instant côté Java) arrivent en chaînes ISO 8601.

export type Role = 'DECLARANT' | 'MAGISTRAT' | 'AUTORITE_TUTELLE' | 'ADMIN'

// ----- POST /auth/register -----
export interface RegisterRequest {
  email: string
  password: string // 8 à 72 caractères
}

export interface UserResponse {
  id: number
  email: string
  role: Role
  // S48 : champs renvoyés à l'administrateur (absents de la réponse d'inscription)
  ressort?: Ressort | null
  actif?: boolean
  motDePasseProvisoire?: boolean
  mfaActif?: boolean
}

/** S48 : compte créé et son mot de passe provisoire, montré une seule fois. */
export interface CreationCompteResponse {
  utilisateur: UserResponse
  motDePasseProvisoire: string
}

/** Entrée du journal d'audit : qui, quoi, quand, d'où, résultat ; aucun contenu métier (S65). */
export interface AuditEventResponse {
  sequence: number
  occurredAt: string
  actor: string
  actorRole: string | null
  action: string
  resource: string | null
  outcome: string | null
  sourceIp: string | null
  service: string | null
  details: string | null
  previousHash: string
  hash: string
}

/** Contrôle de la chaîne de hachages du journal. */
export interface VerificationJournal {
  valid: boolean
  checked: number
  firstBrokenSequence: number | null
  reason: string | null
  headHash: string | null
}

// ----- POST /auth/login -----
export interface LoginRequest {
  email: string
  password: string
}

// Sans MFA : accessToken + tokenType. Avec MFA activee : { mfaRequired: true, mfaToken } (jeton
// intermediaire de 5 min a envoyer avec le code a POST /auth/mfa/verify). Magistrat ou administrateur sans MFA
// (S64) : { mfaSetupRequired: true, mfaToken } (jeton d'enrolement de 10 min pour POST /auth/mfa/enrolement puis
// /auth/mfa/enrolement/activation), sans jeton d'acces. Les champs null sont omis.
export interface LoginResponse {
  accessToken?: string
  tokenType?: string // "Bearer"
  expiresIn?: number // secondes
  mfaRequired?: boolean
  mfaSetupRequired?: boolean
  mfaToken?: string
  passwordChangeRequired?: boolean // S48 : compte créé par un administrateur, mot de passe à choisir
}

// ----- POST /auth/mfa/setup et /auth/mfa/enrolement -----
export interface MfaSetupResponse {
  secret: string // Base32, saisie manuelle
  otpauthUri: string // a afficher en QR code
}

// ----- GET /assujettis -----
export type StatutEcheance = 'A_VENIR' | 'PROCHE' | 'DEPASSEE'

// S69 : catégories d'assujettis ; S25/S70 : juridiction compétente (mêmes codes que le ressort des magistrats)
export type Categorie =
  | 'FONCTIONNAIRE_ETAT'
  | 'AGENT_COLLECTIVITE_TERRITORIALE'
  | 'AGENT_ETABLISSEMENT_PUBLIC'
  | 'ELU_COLLECTIVITE_TERRITORIALE'
  | 'ELU_CHAMBRE_PROFESSIONNELLE'
export type Ressort = 'COUR_DES_COMPTES' | 'CRC_RABAT' | 'CRC_CASABLANCA' | 'CRC_FES' | 'CRC_MARRAKECH'
// S70 : une liste importée reste un brouillon tant que l'autorité de tutelle ne l'a pas validée
export type StatutListe = 'BROUILLON' | 'VALIDEE'

export interface AssujettiResponse {
  id: number
  cin: string
  nom: string
  prenom: string
  email: string
  fonction: string
  organisme: string
  dateEntreeFonction: string
  categorie: Categorie
  libelleCategorie: string
  ressort: Ressort
  echeanceDeclaration: string
  echeanceRenouvellement: string
  statutEcheance: StatutEcheance
  joursRestants: number
  importId: number
  statutListe: StatutListe
  importedAt: string
  importedBy: string
  categorieModifieeLe: string | null
  categorieModifieePar: string | null
  // S47 : situation au regard de l'obligation de déclaration
  conformite: Conformite
  libelleConformite: string
  dernierDepotLe: string | null
  dernierNumeroDepot: string | null
}

export type Conformite = 'DEPOSEE' | 'EN_ATTENTE' | 'EN_RETARD'

// ----- GET /assujettis/conformite (S47) -----
export interface ConformiteResponse {
  total: number
  deposees: number
  enAttente: number
  enRetard: number
  tauxDepot: number // pourcentage arrondi
}

/** S74 : une ligne du tableau de bord de conformité (ensemble ou une catégorie). */
export interface LigneTableauDeBord {
  categorie: Categorie | null
  libelle: string
  assujettis: number
  deposees: number
  enAttente: number
  defaillants: number
  tauxDepot: number // pourcentage arrondi ; 100 si aucun assujetti
  declarations: number
  misesEnDemeure: number
}

/** S74 : tableau de bord ; ressort renseigné quand il est limité à la juridiction d'un magistrat. */
export interface TableauDeBordResponse {
  ressort: Ressort | null
  libelleRessort: string | null
  global: LigneTableauDeBord
  parCategorie: LigneTableauDeBord[]
}

// ----- Import CSV et historique des listes (S11, S70) -----
export interface ImportResultResponse {
  importId: number
  source: string
  importedAt: string
  importedBy: string
  totalLignes: number
  crees: number
  misAJour: number
  statut: StatutListe
  valideeLe: string | null
  valideePar: string | null
}

/** Corps d'un import refusé (422) : une entrée par erreur, ligne 1 = première ligne après l'en-tête. */
export interface ErreurLigneCsv {
  ligne: number
  champ: string
  message: string
}

// ----- GET /assujettis/me/verification -----
// Les champs null sont omis du JSON par le backend : ils sont donc optionnels.
export interface VerificationResponse {
  assujetti: boolean
  accesFormulaire: boolean
  depotAutorise: boolean // S70 : présent sur une liste validée
  message?: string
  formulaireUrl?: string
  echeanceDeclaration?: string
  echeanceRenouvellement?: string
  statutEcheance?: StatutEcheance
  categorie?: Categorie
  ressort?: Ressort
}

// ----- GET /actuator/health (Spring Boot Actuator) -----
export interface HealthResponse {
  status: string
}

// ----- Déclarations (declaration-service, /declarations/**) -----
export type TypeDeclaration = 'INITIALE' | 'RENOUVELLEMENT' | 'CESSATION'
export type StatutDeclaration = 'BROUILLON' | 'SOUMISE'

export interface DeclarationResponse {
  id: number
  type: TypeDeclaration
  statut: StatutDeclaration
  anneeReference: number | null
  observations: string | null
  createdAt: string
  derniereSauvegarde: string | null
  version: number
  soumiseLe: string | null
  numeroDepot: string | null
  dateCessation: string | null
  echeanceDepot: string | null
  horsDelai: boolean | null
  preRemplieDepuis: number | null
  categorieAssujetti: string | null
  ressort: string | null
}

export interface CreateDeclarationRequest {
  type: TypeDeclaration
  dateCessation?: string // obligatoire pour une cessation (ISO)
}

export interface UpdateBrouillonRequest {
  anneeReference?: number
  observations?: string
  version: number // verrou optimiste : 409 si la déclaration a changé entre-temps
  dateCessation?: string
}

export type ModeAcquisition = 'ACHAT' | 'HERITAGE' | 'DONATION' | 'ECHANGE' | 'AUTRE'
export interface BienImmobilier {
  id: number
  adresse: string
  superficie: number // m²
  valeur: number // MAD
  modeAcquisition: ModeAcquisition
}

export type CategorieBienMobilier =
  | 'VEHICULE'
  | 'VALEURS_MOBILIERES'
  | 'COMPTE_BANCAIRE'
  | 'BIJOUX_OBJETS_PRECIEUX'
  | 'MOBILIER'
  | 'AUTRE'
export interface BienMobilier {
  id: number
  categorie: CategorieBienMobilier
  designation: string
  valeurEstimee: number // MAD
}

export type CategorieRevenu =
  | 'TRAITEMENT_SALAIRE'
  | 'PENSION_RETRAITE'
  | 'REVENU_FONCIER'
  | 'REVENU_CAPITAUX_MOBILIERS'
  | 'ACTIVITE_PROFESSIONNELLE'
  | 'AUTRE'
export interface Revenu {
  id: number
  annee: number
  categorie: CategorieRevenu
  source: string
  montantAnnuel: number // MAD
}

export type LienParente = 'CONJOINT' | 'ENFANT_MINEUR'
export interface Beneficiaire {
  id: number
  lienParente: LienParente
  nom: string
  prenom: string
  dateNaissance: string // ISO
}

// ----- Pièces justificatives et récépissé (document-service, /document/**) -----
export interface PieceResponse {
  id: string
  nomFichier: string
  typeMime: string
  taille: number // octets
  empreinteSha256: string
  deposeeLe: string
}

// ----- Espace magistrat (S46) : dossiers de suivi (workflow-service) et examen (declaration-service) -----
export type StatutDossier =
  | 'OUVERT'
  | 'EN_EXAMEN'
  | 'OBSERVATION_EMISE'
  | 'REPONSE_RECUE'
  | 'MISE_EN_DEMEURE'
  | 'TRANSMIS_PARQUET'
  | 'CLOTURE'

export interface DossierResume {
  id: number
  declarationId: number
  numeroDepot: string | null
  typeDeclaration: TypeDeclaration
  anneeReference: number | null
  declarantEmail: string
  categorieAssujetti: string | null
  ressort: string
  statut: StatutDossier
  libelleStatut: string
  soumiseLe: string | null
  ouvertLe: string
  /** S32 : écarts du rapprochement encore à examiner (liste des dossiers) ; null tant qu'il n'est pas arrivé. */
  ecartsAExaminer?: number | null
  /** S35 : score de risque de la déclaration (0 à 100) et son niveau ; null tant qu'il n'est pas calculé. */
  scoreRisque?: number | null
  niveauRisque?: NiveauRisque | null
}

/** S35 : ordre de la liste des dossiers, par date de dépôt (par défaut) ou par score de risque décroissant. */
export type TriDossiers = 'depot' | 'risque'

export interface PageDossiers {
  dossiers: DossierResume[]
  page: number
  taille: number
  total: number
}

export interface ObservationDossier {
  id: number
  texte: string
  auteur: string
  emiseLe: string
  delaiJours: number
  echeance: string
  enAttente: boolean
  reponse: string | null
  repondueLe: string | null
  horsDelai: boolean | null
  miseEnDemeureLe: string | null
  echeanceRegularisation: string | null
}

export interface DossierResponse extends DossierResume {
  libelleRessort: string
  examinateur: string | null
  examenDebuteLe: string | null
  clotureLe: string | null
  cloturePar: string | null
  motifCloture: string | null
  transmisLe: string | null
  transmisPar: string | null
  motifTransmission: string | null
  misAJourLe: string
  version: number
  observations: ObservationDossier[]
}

export interface EtapeDossier {
  ancienStatut: StatutDossier | null
  nouveauStatut: StatutDossier
  acteur: string
  survenueLe: string
  libelle: string
}

// ----- S31 à S33 : rapprochement avec les administrations (workflow-service, résultat de reconciliation-service) -----
export type SourceAdministration = 'DGI' | 'ANCFCC' | 'NARSA'
export type TypeEcart = 'BIEN_IMMOBILIER_NON_DECLARE' | 'VEHICULE_NON_DECLARE' | 'REVENUS_SOUS_DECLARES'
/** Rattachement de la fiche de l'administration à l'agent : par son CIN, ou par son seul nom (homonymie possible). */
export type Correspondance = 'CIN' | 'NOM'
export type StatutEcart = 'A_EXAMINER' | 'FAUX_POSITIF' | 'CONFIRME'
export type DecisionSurEcart = Exclude<StatutEcart, 'A_EXAMINER'>

export interface DecisionEcart {
  decision: DecisionSurEcart
  libelleDecision: string
  motif: string
  magistrat: string
  decideLe: string
}

export interface EcartRapprochement {
  id: number
  source: SourceAdministration
  libelleSource: string
  type: TypeEcart
  libelleType: string
  correspondance: Correspondance
  libelleCorrespondance: string
  reference: string
  detail: string
  statut: StatutEcart
  libelleStatut: string
  decideLe: string | null
  decidePar: string | null
  /** Historique des décisions sur l'écart, de la plus ancienne à la plus récente. */
  decisions: DecisionEcart[]
}

export interface RapprochementResponse {
  /** Faux tant que reconciliation-service n'a pas répondu (sources et écarts vides). */
  effectue: boolean
  effectueLe: string | null
  sources: { code: SourceAdministration; libelle: string }[]
  nombreEcarts: number
  aExaminer: number
  ecarts: EcartRapprochement[]
  /** S34/S36 : score de risque de la déclaration et ses facteurs principaux ; null sans score. */
  risque?: RisqueDeclaration | null
}

// ----- S34 à S36 : score de risque (scoring-service, modèle entraîné sur des données synthétiques) -----
export type NiveauRisque = 'FAIBLE' | 'MOYEN' | 'ELEVE'
export type FacteurRisque =
  | 'ECARTS_IMMOBILIERS'
  | 'ECARTS_VEHICULES'
  | 'ECARTS_REVENUS'
  | 'ECARTS_PAR_NOM'
  | 'PATRIMOINE_SUR_REVENUS'
  | 'PROGRESSION_PATRIMOINE'
  | 'DEPOT_HORS_DELAI'

export interface FacteurDuScore {
  code: FacteurRisque
  libelle: string
  /** Valeur de l'indicateur : nombre d'écarts, années de revenus, 1 pour un dépôt hors délai. */
  valeur: number
  /** Part de la hausse du score due à ce facteur, en %. */
  part: number
}

export interface RisqueDeclaration {
  score: number
  niveau: NiveauRisque
  libelleNiveau: string
  /** Du plus fort au plus faible ; au plus trois. */
  facteurs: FacteurDuScore[]
  modele: string
}

export interface DeclarationExamen {
  declaration: DeclarationResponse
  declarantEmail: string
  biensImmobiliers: BienImmobilier[]
  biensMobiliers: { biens: BienMobilier[]; total: number }
  revenus: { revenus: Revenu[]; total: number }
  beneficiaires: Beneficiaire[]
}

// S38/S71/S49 : centre de notifications (notification-service) ; S37 : rappels avant échéance
export type TypeNotification = 'DEPOT_CONFIRME' | 'OBSERVATION' | 'MISE_EN_DEMEURE' | 'RAPPEL_ECHEANCE' | 'ECARTS_DETECTES'

export interface NotificationResponse {
  id: number
  type: TypeNotification
  titre: string
  message: string
  lien: string | null
  creeLe: string
  lue: boolean
}
