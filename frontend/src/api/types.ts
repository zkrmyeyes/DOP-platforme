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

export interface AssujettiResponse {
  id: number
  cin: string
  nom: string
  prenom: string
  email: string
  fonction: string
  organisme: string
  dateEntreeFonction: string
  echeanceDeclaration: string
  echeanceRenouvellement: string
  statutEcheance: StatutEcheance
  joursRestants: number
  importedAt: string
  importedBy: string
}

// ----- GET /assujettis/me/verification -----
// Les champs null sont omis du JSON par le backend : ils sont donc optionnels.
export interface VerificationResponse {
  assujetti: boolean
  accesFormulaire: boolean
  message?: string
  formulaireUrl?: string
  echeanceDeclaration?: string
  echeanceRenouvellement?: string
  statutEcheance?: StatutEcheance
}

// ----- GET /actuator/health (Spring Boot Actuator) -----
export interface HealthResponse {
  status: string
}
