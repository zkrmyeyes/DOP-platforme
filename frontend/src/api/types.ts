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
