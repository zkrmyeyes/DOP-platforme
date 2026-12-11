import { download, request, upload } from './client'
import { ApiError } from './errors'
import type {
  AssujettiResponse,
  ConformiteResponse,
  TableauDeBordResponse,
  ImportResultResponse,
  Beneficiaire,
  BienImmobilier,
  BienMobilier,
  CreateDeclarationRequest,
  DeclarationExamen,
  DeclarationResponse,
  DecisionSurEcart,
  DossierResponse,
  EtapeDossier,
  PageDossiers,
  RapprochementResponse,
  StatutDossier,
  TriDossiers,
  PieceResponse,
  Revenu,
  UpdateBrouillonRequest,
  HealthResponse,
  LoginRequest,
  LoginResponse,
  MfaSetupResponse,
  RegisterRequest,
  UserResponse,
  AuditEventResponse,
  CreationCompteResponse,
  Role,
  Ressort,
  VerificationJournal,
  NotificationResponse,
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

/** S48 : mot de passe définitif d'un compte créé par un administrateur ; la connexion continue ensuite. */
export function choisirMotDePasse(mfaToken: string, nouveauMotDePasse: string): Promise<LoginResponse> {
  return request<LoginResponse>('/auth/mot-de-passe/initial', {
    method: 'POST',
    body: { mfaToken, nouveauMotDePasse },
    authenticated: false,
  })
}

/** S68 : demande d'un lien de réinitialisation ; réponse identique que le compte existe ou non. */
export function demanderReinitialisation(email: string): Promise<void> {
  return request<void>('/auth/mot-de-passe/oubli', { method: 'POST', body: { email }, authenticated: false })
}

/** S68 : nouveau mot de passe avec le jeton du lien reçu par courriel (usage unique, 30 minutes). */
export function reinitialiserMotDePasse(jeton: string, nouveauMotDePasse: string): Promise<void> {
  return request<void>('/auth/mot-de-passe/reinitialisation', {
    method: 'POST',
    body: { jeton, nouveauMotDePasse },
    authenticated: false,
  })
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
/** S47 : indicateur de conformité (déposées, en attente, en retard). */
/** S74 : tableau de bord de conformité (autorité de tutelle : toute la liste ; magistrat : son ressort). */
export function tableauDeBord(): Promise<TableauDeBordResponse> {
  return request<TableauDeBordResponse>('/assujettis/tableau-de-bord')
}

export function indicateurConformite(): Promise<ConformiteResponse> {
  return request<ConformiteResponse>('/assujettis/conformite')
}

/** S11 : import d'une liste CSV (champ multipart "file") ; 422 avec le détail des lignes en erreur. */
export function importerListe(fichier: File): Promise<ImportResultResponse> {
  const form = new FormData()
  form.append('file', fichier)
  return upload<ImportResultResponse>('/assujettis/import', form)
}

export function historiqueImports(): Promise<ImportResultResponse[]> {
  return request<ImportResultResponse[]>('/assujettis/imports')
}

/** S70 : validation définitive d'une liste importée (les dépôts de ses assujettis deviennent possibles). */
export function validerListe(importId: number): Promise<ImportResultResponse> {
  return request<ImportResultResponse>(`/assujettis/imports/${importId}/validation`, { method: 'POST' })
}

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

// ----- Déclarations (S44) : brouillon, sections, soumission -----

export function mesDeclarations(): Promise<DeclarationResponse[]> {
  return request<DeclarationResponse[]>('/declarations')
}

export function creerDeclaration(data: CreateDeclarationRequest): Promise<DeclarationResponse> {
  return request<DeclarationResponse>('/declarations', { method: 'POST', body: data })
}

export function lireDeclaration(id: number): Promise<DeclarationResponse> {
  return request<DeclarationResponse>(`/declarations/${id}`)
}

export function sauvegarderBrouillon(id: number, data: UpdateBrouillonRequest): Promise<DeclarationResponse> {
  return request<DeclarationResponse>(`/declarations/${id}/brouillon`, { method: 'PATCH', body: data })
}

export function soumettreDeclaration(id: number, version: number): Promise<DeclarationResponse> {
  return request<DeclarationResponse>(`/declarations/${id}/soumission`, {
    method: 'POST',
    body: { attestationSurLHonneur: true, version },
  })
}

/** Accès commun aux sections « liste d'éléments » d'une déclaration (biens, revenus, bénéficiaires). */
export interface RessourceSection<T, D> {
  lister: (declarationId: number) => Promise<{ elements: T[]; total?: number }>
  ajouter: (declarationId: number, data: D) => Promise<T>
  modifier: (declarationId: number, id: number, data: D) => Promise<T>
  supprimer: (declarationId: number, id: number) => Promise<void>
}

function ressource<T, D>(segment: string, extraire: (corps: unknown) => { elements: T[]; total?: number }): RessourceSection<T, D> {
  const base = (declarationId: number) => `/declarations/${declarationId}/${segment}`
  return {
    lister: async (declarationId) => extraire(await request<unknown>(base(declarationId))),
    ajouter: (declarationId, data) => request<T>(base(declarationId), { method: 'POST', body: data }),
    modifier: (declarationId, id, data) => request<T>(`${base(declarationId)}/${id}`, { method: 'PUT', body: data }),
    supprimer: (declarationId, id) => request<void>(`${base(declarationId)}/${id}`, { method: 'DELETE' }),
  }
}

export type DonneesBienImmobilier = Omit<BienImmobilier, 'id'>
export type DonneesBienMobilier = Omit<BienMobilier, 'id'>
export type DonneesRevenu = Omit<Revenu, 'id' | 'annee'>
export type DonneesBeneficiaire = Omit<Beneficiaire, 'id'>

export const biensImmobiliers = ressource<BienImmobilier, DonneesBienImmobilier>('biens-immobiliers', (c) => ({
  elements: c as BienImmobilier[],
}))
export const biensMobiliers = ressource<BienMobilier, DonneesBienMobilier>('biens-mobiliers', (c) => {
  const { biens, total } = c as { biens: BienMobilier[]; total: number }
  return { elements: biens, total }
})
export const revenus = ressource<Revenu, DonneesRevenu>('revenus', (c) => {
  const { revenus: liste, total } = c as { revenus: Revenu[]; total: number }
  return { elements: liste, total }
})
export const beneficiaires = ressource<Beneficiaire, DonneesBeneficiaire>('beneficiaires', (c) => ({
  elements: c as Beneficiaire[],
}))

// ----- Pièces justificatives et récépissé (S45, document-service) -----

export function listerPieces(declarationId: number): Promise<PieceResponse[]> {
  return request<PieceResponse[]>(`/document/declarations/${declarationId}/pieces`)
}

export function deposerPieces(declarationId: number, fichiers: File[]): Promise<PieceResponse[]> {
  const form = new FormData()
  fichiers.forEach((f) => form.append('fichiers', f))
  return upload<PieceResponse[]>(`/document/declarations/${declarationId}/pieces`, form)
}

export function supprimerPiece(declarationId: number, pieceId: string): Promise<void> {
  return request<void>(`/document/declarations/${declarationId}/pieces/${encodeURIComponent(pieceId)}`, {
    method: 'DELETE',
  })
}

export function telechargerPiece(declarationId: number, pieceId: string) {
  return download(`/document/declarations/${declarationId}/pieces/${encodeURIComponent(pieceId)}`)
}

/** Récépissé PDF signé du dépôt (S24), disponible dès la soumission. */
export function telechargerRecepisse(declarationId: number) {
  return download(`/document/declarations/${declarationId}/recepisse`)
}

// ----- Espace magistrat (S46) : dossiers de son ressort, examen, observations, clôture, parquet -----

export function listerDossiers(
  params: { statut?: StatutDossier; tri?: TriDossiers; page?: number; taille?: number } = {},
): Promise<PageDossiers> {
  const query = new URLSearchParams()
  if (params.statut) query.set('statut', params.statut)
  if (params.tri && params.tri !== 'depot') query.set('tri', params.tri) // S35 : par défaut, par date de dépôt
  query.set('page', String(params.page ?? 0))
  query.set('taille', String(params.taille ?? 20))
  return request<PageDossiers>(`/workflow/dossiers?${query.toString()}`)
}

export function lireDossier(id: number): Promise<DossierResponse> {
  return request<DossierResponse>(`/workflow/dossiers/${id}`)
}

export function historiqueDossier(id: number): Promise<EtapeDossier[]> {
  return request<EtapeDossier[]>(`/workflow/dossiers/${id}/historique`)
}

export function ouvrirExamen(id: number): Promise<DossierResponse> {
  return request<DossierResponse>(`/workflow/dossiers/${id}/examen`, { method: 'POST' })
}

export function emettreObservation(id: number, texte: string): Promise<DossierResponse> {
  return request<DossierResponse>(`/workflow/dossiers/${id}/observations`, { method: 'POST', body: { texte } })
}

export function cloturerDossier(id: number, motif: string): Promise<DossierResponse> {
  return request<DossierResponse>(`/workflow/dossiers/${id}/cloture`, { method: 'POST', body: { motif } })
}

export function transmettreAuParquet(id: number, motif: string): Promise<DossierResponse> {
  return request<DossierResponse>(`/workflow/dossiers/${id}/transmission-parquet`, { method: 'POST', body: { motif } })
}

/** S31/S32 : rapprochement de la déclaration avec la DGI, l'ANCFCC et la NARSA (« effectue » faux s'il est en cours). */
export function lireRapprochement(id: number): Promise<RapprochementResponse> {
  return request<RapprochementResponse>(`/workflow/dossiers/${id}/rapprochement`)
}

/** S33 : qualification d'un écart (faux positif ou confirmé) avec son motif ; renvoie le rapprochement à jour. */
export function qualifierEcart(id: number, ecartId: number, decision: DecisionSurEcart, motif: string): Promise<RapprochementResponse> {
  return request<RapprochementResponse>(`/workflow/dossiers/${id}/ecarts/${ecartId}/decision`, { method: 'POST', body: { decision, motif } })
}

/** Déclaration déposée complète, pour le magistrat de son ressort (404 sinon). */
export function lireDeclarationEnExamen(declarationId: number): Promise<DeclarationExamen> {
  return request<DeclarationExamen>(`/declarations/examen/${declarationId}`)
}

export function listerPiecesEnExamen(declarationId: number): Promise<PieceResponse[]> {
  return request<PieceResponse[]>(`/document/examen/declarations/${declarationId}/pieces`)
}

export function telechargerPieceEnExamen(declarationId: number, pieceId: string) {
  return download(`/document/examen/declarations/${declarationId}/pieces/${encodeURIComponent(pieceId)}`)
}

// ---------- S48 : espace administrateur (rôle ADMIN, sinon 403) ----------
// S65 : l'administrateur gère les comptes et consulte le journal, jamais le contenu des déclarations.

export function listerComptes(): Promise<UserResponse[]> {
  return request<UserResponse[]>('/auth/users')
}

/** Le mot de passe provisoire n'est renvoyé qu'une fois : l'écran l'affiche puis l'oublie. */
export function creerCompte(email: string, role: Role, ressort: Ressort | null): Promise<CreationCompteResponse> {
  return request<CreationCompteResponse>('/auth/users', { method: 'POST', body: { email, role, ressort } })
}

export function changerRoleCompte(id: number, role: Role): Promise<UserResponse> {
  return request<UserResponse>(`/auth/users/${id}/role`, { method: 'PUT', body: { role } })
}

export function changerRessortCompte(id: number, ressort: Ressort): Promise<UserResponse> {
  return request<UserResponse>(`/auth/users/${id}/ressort`, { method: 'PUT', body: { ressort } })
}

export function changerStatutCompte(id: number, actif: boolean): Promise<UserResponse> {
  return request<UserResponse>(`/auth/users/${id}/statut`, { method: 'PUT', body: { actif } })
}

/** S64 : appareil perdu ; l'utilisateur se réenrôlera à sa prochaine connexion. */
/** S68 : nouveau mot de passe provisoire (montré une fois, valable 72 heures). */
export function reinitialiserMotDePasseCompte(id: number): Promise<CreationCompteResponse> {
  return request<CreationCompteResponse>(`/auth/users/${id}/mot-de-passe`, { method: 'PUT' })
}

export function reinitialiserMfaCompte(id: number): Promise<void> {
  return request<void>(`/auth/users/${id}/mfa`, { method: 'DELETE' })
}

export interface FiltreJournal {
  actor?: string
  action?: string
  page: number
  size: number
}

export function journalAudit(filtre: FiltreJournal): Promise<AuditEventResponse[]> {
  const params = new URLSearchParams()
  if (filtre.actor?.trim()) params.set('actor', filtre.actor.trim())
  if (filtre.action?.trim()) params.set('action', filtre.action.trim())
  params.set('page', String(filtre.page))
  params.set('size', String(filtre.size))
  return request<AuditEventResponse[]>(`/audit/events?${params.toString()}`)
}

export function verifierJournal(): Promise<VerificationJournal> {
  return request<VerificationJournal>('/audit/events/verify')
}

// ---------- S49 : centre de notifications (tout utilisateur connecté, ses notifications seulement) ----------

export function mesNotifications(limite = 50): Promise<NotificationResponse[]> {
  return request<NotificationResponse[]>(`/notification/mes-notifications?limite=${limite}`)
}

export function nombreNotificationsNonLues(): Promise<{ nombre: number }> {
  return request<{ nombre: number }>('/notification/mes-notifications/non-lues')
}

export function marquerNotificationLue(id: number): Promise<void> {
  return request<void>(`/notification/mes-notifications/${id}/lue`, { method: 'POST' })
}

export function marquerToutesNotificationsLues(): Promise<void> {
  return request<void>('/notification/mes-notifications/lues', { method: 'POST' })
}
