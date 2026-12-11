// S83 - Maquettes d'API (MSW) pour développer le front sans le backend : connexion, inscription et lecture des
// listes d'assujettis. Mêmes chemins, statuts et messages d'erreur que la gateway et les services (auth-service,
// assujettis-service) ; les autres appels partent vers le vrai backend s'il tourne. Actives seulement en
// développement avec VITE_USE_MOCKS=true (voir main.tsx), jamais dans le build de production.
import { http, HttpResponse } from 'msw'
import type { LoginRequest, LoginResponse, RegisterRequest, Ressort, Role, StatutDossier, UserResponse } from '../api/types'
import * as donnees from './donnees'

/** Préfixe vu par le navigateur (client.ts) : en développement, Vite relaie /api vers la gateway. */
const API = '/api'
const DUREE_JETON_S = 15 * 60
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

interface Compte {
  id: number
  email: string
  motDePasse: string
  role: Role
  ressort: Ressort | null
}

// Comptes connus des maquettes : ceux de démonstration, plus les inscriptions de la session (perdues au
// rechargement de la page, comme le reste de l'état des maquettes).
const comptes = new Map<string, Compte>()

/** Remet les maquettes dans leur état initial (comptes inscrits oubliés). */
export function reinitialiserMaquettes(): void {
  comptes.clear()
  for (const c of donnees.COMPTES_DE_DEMONSTRATION) comptes.set(c.email, { ...c })
}
reinitialiserMaquettes()

function base64Url(valeur: unknown): string {
  const octets = new TextEncoder().encode(JSON.stringify(valeur))
  return btoa(String.fromCharCode(...octets)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

/** Jeton au format de celui d'auth-service ; signature factice, que le front ne vérifie pas. */
export function jetonMaquette(compte: Pick<Compte, 'email' | 'role' | 'ressort'>, maintenant = Date.now()): string {
  const iat = Math.floor(maintenant / 1000)
  const claims = { sub: compte.email, role: compte.role, ...(compte.ressort ? { ressort: compte.ressort } : {}),
    iss: 'dop-maquettes-msw', iat, exp: iat + DUREE_JETON_S }
  return `${base64Url({ alg: 'none', typ: 'JWT' })}.${base64Url(claims)}.maquette`
}

/** Claims du jeton d'une requête (en-tête Authorization), ou null s'il manque ou a expiré. */
function porteur(request: Request): { role: Role; ressort: Ressort | null } | null {
  const [type, jeton] = (request.headers.get('Authorization') ?? '').split(' ')
  if (type !== 'Bearer' || !jeton) return null
  try {
    const segment = jeton.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
    const json = new TextDecoder().decode(Uint8Array.from(atob(segment), (c) => c.charCodeAt(0)))
    const claims = JSON.parse(json) as { role?: Role; ressort?: Ressort; exp?: number }
    if (!claims.role || (claims.exp !== undefined && claims.exp * 1000 < Date.now())) return null
    return { role: claims.role, ressort: claims.ressort ?? null }
  } catch {
    return null
  }
}

async function corps<T>(request: Request): Promise<Partial<T> | null> {
  try {
    return (await request.json()) as Partial<T>
  } catch {
    return null
  }
}

const erreur = (status: number, message: string) => HttpResponse.json({ error: message }, { status })
// Comme les services : sans jeton valide 401, rôle sans droit sur la ressource 403, tous deux sans corps
const nonAuthentifie = () => new HttpResponse(null, { status: 401 })
const interdit = () => new HttpResponse(null, { status: 403 })

/** Réponse de refus si la requête n'a pas de jeton valide (401) ou pas ce rôle (403), sinon null. */
function seulement(request: Request, role: Role): Response | null {
  const p = porteur(request)
  if (!p) return nonAuthentifie()
  return p.role === role ? null : interdit()
}

/** Lecture réservée à l'autorité de tutelle (S43, S65 : l'administrateur n'a pas accès au contenu métier). */
const tutelleSeulement = (request: Request) => seulement(request, 'AUTORITE_TUTELLE')

export const handlers = [
  http.post(`${API}/auth/login`, async ({ request }) => {
    const req = await corps<LoginRequest>(request)
    if (!req?.email || !req.password) return erreur(400, 'Données invalides')
    const compte = comptes.get(req.email.trim().toLowerCase())
    if (!compte || compte.motDePasse !== req.password) return erreur(401, 'Identifiants invalides')
    const reponse: LoginResponse = { accessToken: jetonMaquette(compte), tokenType: 'Bearer', expiresIn: DUREE_JETON_S }
    return HttpResponse.json(reponse)
  }),

  http.post(`${API}/auth/register`, async ({ request }) => {
    const req = await corps<RegisterRequest>(request)
    const email = req?.email?.trim().toLowerCase() ?? ''
    const motDePasse = req?.password ?? ''
    if (!EMAIL.test(email) || motDePasse.length < 8 || motDePasse.length > 72) return erreur(400, 'Données invalides')
    if (comptes.has(email)) return erreur(409, 'Inscription impossible avec cet email')
    const compte: Compte = { id: Math.max(...[...comptes.values()].map((c) => c.id)) + 1, email,
      motDePasse, role: 'DECLARANT', ressort: null }
    comptes.set(email, compte)
    const reponse: UserResponse = { id: compte.id, email, role: compte.role }
    return HttpResponse.json(reponse, { status: 201 })
  }),

  http.get(`${API}/assujettis`, ({ request }) => {
    const refus = tutelleSeulement(request)
    if (refus) return refus
    const categorie = new URL(request.url).searchParams.get('categorie')
    const liste = donnees.assujettis()
    return HttpResponse.json(categorie ? liste.filter((a) => a.categorie === categorie) : liste)
  }),

  http.get(`${API}/assujettis/conformite`, ({ request }) =>
    tutelleSeulement(request) ?? HttpResponse.json(donnees.conformite())),

  http.get(`${API}/assujettis/imports`, ({ request }) =>
    tutelleSeulement(request) ?? HttpResponse.json(donnees.imports())),

  // ----- S85 : pages d'accueil des autres rôles (lecture seule), pour les montrer et les auditer sans backend -----

  http.get(`${API}/assujettis/me/verification`, ({ request }) =>
    seulement(request, 'DECLARANT') ?? HttpResponse.json(donnees.verificationDeclarant())),

  http.get(`${API}/declarations`, ({ request }) =>
    seulement(request, 'DECLARANT') ?? HttpResponse.json(donnees.declarations())),

  http.get(`${API}/workflow/dossiers`, ({ request }) => {
    const refus = seulement(request, 'MAGISTRAT')
    if (refus) return refus
    const p = porteur(request)
    if (!p?.ressort)
      return erreur(403, "Aucun ressort n'est affecté à ce compte magistrat : demander à l'administrateur de l'affecter")
    const params = new URL(request.url).searchParams
    const statut = params.get('statut') as StatutDossier | null
    const tri = params.get('tri') === 'risque' ? 'risque' : 'depot'
    return HttpResponse.json(donnees.dossiers(p.ressort, statut, new Date(), tri))
  }),

  http.get(`${API}/auth/users`, ({ request }) => {
    const refus = seulement(request, 'ADMIN')
    if (refus) return refus
    const liste: UserResponse[] = [...comptes.values()].map((c) => ({
      id: c.id, email: c.email, role: c.role, ressort: c.ressort, actif: true, motDePasseProvisoire: false,
      mfaActif: c.role === 'MAGISTRAT' || c.role === 'ADMIN',
    }))
    return HttpResponse.json(liste)
  }),

  http.get(`${API}/audit/events/verify`, ({ request }) => {
    const refus = seulement(request, 'ADMIN')
    if (refus) return refus
    const journal = donnees.journal()
    return HttpResponse.json({ valid: true, checked: journal.length, firstBrokenSequence: null, reason: null,
      headHash: journal[0].hash })
  }),

  http.get(`${API}/audit/events`, ({ request }) => {
    const refus = seulement(request, 'ADMIN')
    if (refus) return refus
    const params = new URL(request.url).searchParams
    const acteur = params.get('actor')?.toLowerCase()
    const action = params.get('action')?.toUpperCase()
    return HttpResponse.json(donnees.journal().filter((e) =>
      (!acteur || e.actor.toLowerCase().includes(acteur)) && (!action || e.action === action)))
  }),

  // Cloche des notifications (S49), présente sur toutes les pages d'un utilisateur connecté : sans maquette, elle
  // appellerait le backend absent chaque minute. Aucune notification dans les maquettes.
  http.get(`${API}/notification/mes-notifications/non-lues`, ({ request }) =>
    porteur(request) ? HttpResponse.json({ nombre: 0 }) : nonAuthentifie()),
  http.get(`${API}/notification/mes-notifications`, ({ request }) =>
    porteur(request) ? HttpResponse.json([]) : nonAuthentifie()),

  http.get(`${API}/assujettis/tableau-de-bord`, ({ request }) => {
    const p = porteur(request)
    if (!p) return nonAuthentifie()
    if (p.role === 'AUTORITE_TUTELLE') return HttpResponse.json(donnees.tableauDeBord(null))
    if (p.role !== 'MAGISTRAT') return interdit()
    if (!p.ressort)
      return erreur(403, "Aucun ressort n'est affecté à ce compte magistrat : demander à l'administrateur de l'affecter")
    return HttpResponse.json(donnees.tableauDeBord(p.ressort))
  }),
]
