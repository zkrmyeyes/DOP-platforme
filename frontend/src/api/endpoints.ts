import { request } from './client'
import { ApiError } from './errors'
import type {
  AssujettiResponse,
  HealthResponse,
  LoginRequest,
  LoginResponse,
  MfaSetupResponse,
  RegisterRequest,
  UserResponse,
  VerificationResponse,
} from './types'

// Les composants appellent uniquement ces fonctions : aucun chemin d'API n'est écrit ailleurs.

export function register(data: RegisterRequest): Promise<UserResponse> {
  return request<UserResponse>('/auth/register', { method: 'POST', body: data, authenticated: false })
}

export function login(data: LoginRequest): Promise<LoginResponse> {
  return request<LoginResponse>('/auth/login', { method: 'POST', body: data, authenticated: false })
}

// Étapes de connexion avec second facteur (S86, S64). Le corps porte la preuve (jeton intermédiaire + code) :
// authenticated: false, un 401 y signifie « code ou jeton intermédiaire refusé », pas « session expirée ».

/** Défi MFA : jeton intermédiaire (mfaRequired) + code à 6 chiffres contre le jeton d'accès. */
export function verifierCodeMfa(mfaToken: string, code: string): Promise<LoginResponse> {
  return request<LoginResponse>('/auth/mfa/verify', { method: 'POST', body: { mfaToken, code }, authenticated: false })
}

/** Enrôlement forcé (magistrat, administrateur) : secret et URI du QR code. */
export function demarrerEnrolementMfa(mfaToken: string): Promise<MfaSetupResponse> {
  return request<MfaSetupResponse>('/auth/mfa/enrolement', { method: 'POST', body: { mfaToken }, authenticated: false })
}

/** Premier code de l'application : active le MFA et termine la connexion (jeton d'accès). */
export function activerEnrolementMfa(mfaToken: string, code: string): Promise<LoginResponse> {
  return request<LoginResponse>('/auth/mfa/enrolement/activation', {
    method: 'POST',
    body: { mfaToken, code },
    authenticated: false,
  })
}

// Réservé au rôle AUTORITE_TUTELLE (sinon 403). S65 : l'administrateur n'a aucun accès au contenu métier.
export function listerAssujettis(): Promise<AssujettiResponse[]> {
  return request<AssujettiResponse[]>('/assujettis')
}

// Réservé au rôle DECLARANT (sinon 403).
export function verifierMonStatut(): Promise<VerificationResponse> {
  return request<VerificationResponse>('/assujettis/me/verification')
}

function isHealthBody(body: unknown): body is HealthResponse {
  return typeof body === 'object' && body !== null && typeof (body as HealthResponse).status === 'string'
}

// Actuator répond 503 avec { "status": "DOWN" } quand un composant est en panne :
// c'est une réponse valide pour nous, pas une erreur.
export async function getHealth(): Promise<HealthResponse> {
  try {
    return await request<HealthResponse>('/actuator/health', { authenticated: false })
  } catch (error) {
    if (error instanceof ApiError && error.status === 503 && isHealthBody(error.body)) {
      return error.body
    }
    throw error
  }
}
