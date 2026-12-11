import { fireEvent, render, screen, within } from '@testing-library/react'
import { getResponse } from 'msw'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setTokenProvider } from '../api/client'
import { listerAssujettis, login, register } from '../api/endpoints'
import { ApiError } from '../api/errors'
import type {
  AssujettiResponse,
  AuditEventResponse,
  DeclarationResponse,
  PageDossiers,
  TableauDeBordResponse,
  UserResponse,
} from '../api/types'
import { AuthProvider } from '../auth/AuthContext'
import { readAccessToken } from '../auth/jwt'
import Assujettis from '../pages/Assujettis'
import Login from '../pages/Login'
import * as donnees from './donnees'
import { handlers, jetonMaquette, reinitialiserMaquettes } from './handlers'

// S83 : les maquettes répondent aux requêtes que le front envoie vraiment (client.ts, préfixe /api). fetch est
// remplacé par la résolution des handlers de MSW, sans service worker : mêmes réponses que dans le navigateur.
const ORIGINE = 'http://localhost:3000'

function brancherMaquettes(): string[] {
  const appels: string[] = []
  vi.stubGlobal('fetch', async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = new URL(String(input), ORIGINE)
    const requete = new Request(url, { method: init?.method, headers: init?.headers, body: init?.body })
    appels.push(`${requete.method} ${url.pathname}${url.search}`)
    const reponse = await getResponse(handlers, requete)
    if (!reponse) throw new TypeError(`Aucune maquette pour ${requete.method} ${url.pathname}`)
    return reponse
  })
  return appels
}

async function appeler(methode: string, chemin: string, options: { corps?: unknown; jeton?: string } = {}) {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (options.corps !== undefined) headers['Content-Type'] = 'application/json'
  if (options.jeton) headers.Authorization = `Bearer ${options.jeton}`
  const requete = new Request(`${ORIGINE}/api${chemin}`, {
    method: methode,
    headers,
    body: options.corps === undefined ? undefined : JSON.stringify(options.corps),
  })
  const reponse = await getResponse(handlers, requete)
  if (!reponse) throw new Error(`Aucune maquette pour ${methode} ${chemin}`)
  const texte = await reponse.text()
  return { status: reponse.status, corps: texte ? (JSON.parse(texte) as unknown) : null }
}

const jeton = (email: string) => {
  const compte = donnees.COMPTES_DE_DEMONSTRATION.find((c) => c.email === email)
  if (!compte) throw new Error(email)
  return jetonMaquette(compte)
}
const TUTELLE = `tutelle@${donnees.DOMAINE}`
const DECLARANT = `declarant@${donnees.DOMAINE}`
const MAGISTRAT = `magistrat@${donnees.DOMAINE}`
const ADMIN = `admin@${donnees.DOMAINE}`

beforeEach(() => reinitialiserMaquettes())
afterEach(() => {
  vi.unstubAllGlobals()
  setTokenProvider(() => null)
})

describe('Maquettes /auth/login et /auth/register (S83)', () => {
  it("compte de démonstration : jeton d'accès lisible par le front, valable 15 minutes", async () => {
    for (const compte of donnees.COMPTES_DE_DEMONSTRATION) {
      const { status, corps } = await appeler('POST', '/auth/login', {
        corps: { email: compte.email, password: donnees.MOT_DE_PASSE_DEMO },
      })
      expect(status).toBe(200)
      const reponse = corps as { accessToken: string; tokenType: string; expiresIn: number }
      expect(reponse.tokenType).toBe('Bearer')
      expect(reponse.expiresIn).toBe(900)
      const claims = readAccessToken(reponse.accessToken)
      expect(claims).toMatchObject({ email: compte.email, role: compte.role, ressort: compte.ressort })
      expect(claims?.expiresAt).toBeGreaterThan(Date.now() + 890_000)
    }
  })

  it('mauvais mot de passe, compte inconnu, corps incomplet : mêmes réponses que auth-service', async () => {
    expect(await appeler('POST', '/auth/login', { corps: { email: TUTELLE, password: 'autre-mot-de-passe' } }))
      .toEqual({ status: 401, corps: { error: 'Identifiants invalides' } })
    expect(await appeler('POST', '/auth/login', { corps: { email: `inconnu@${donnees.DOMAINE}`, password: 'x'.repeat(9) } }))
      .toEqual({ status: 401, corps: { error: 'Identifiants invalides' } })
    expect(await appeler('POST', '/auth/login', { corps: { email: TUTELLE } }))
      .toEqual({ status: 400, corps: { error: 'Données invalides' } })
  })

  it('inscription : compte déclarant créé, connexion possible, email déjà pris refusé', async () => {
    const email = `nouveau.declarant@${donnees.DOMAINE}`
    const cree = await appeler('POST', '/auth/register', { corps: { email, password: 'MotDePasse-1' } })
    expect(cree.status).toBe(201)
    expect(cree.corps).toEqual({ id: 5, email, role: 'DECLARANT' })

    const connexion = await appeler('POST', '/auth/login', { corps: { email, password: 'MotDePasse-1' } })
    expect(readAccessToken((connexion.corps as { accessToken: string }).accessToken)?.role).toBe('DECLARANT')

    expect(await appeler('POST', '/auth/register', { corps: { email: email.toUpperCase(), password: 'MotDePasse-2' } }))
      .toEqual({ status: 409, corps: { error: 'Inscription impossible avec cet email' } })
    expect(await appeler('POST', '/auth/register', { corps: { email: DECLARANT, password: 'MotDePasse-2' } }))
      .toEqual({ status: 409, corps: { error: 'Inscription impossible avec cet email' } })
  })

  it('inscription refusée : email invalide, mot de passe de moins de 8 ou de plus de 72 caractères', async () => {
    for (const corps of [
      { email: 'pas-un-email', password: 'MotDePasse-1' },
      { email: `court@${donnees.DOMAINE}`, password: '1234567' },
      { email: `long@${donnees.DOMAINE}`, password: 'x'.repeat(73) },
    ])
      expect(await appeler('POST', '/auth/register', { corps })).toEqual({ status: 400, corps: { error: 'Données invalides' } })
  })

  it("les inscriptions sont oubliées à la remise à zéro (rechargement de la page)", async () => {
    const email = `ephemere@${donnees.DOMAINE}`
    await appeler('POST', '/auth/register', { corps: { email, password: 'MotDePasse-1' } })
    reinitialiserMaquettes()
    expect((await appeler('POST', '/auth/login', { corps: { email, password: 'MotDePasse-1' } })).status).toBe(401)
  })
})

describe('Maquettes /assujettis (S83)', () => {
  it("liste réservée à l'autorité de tutelle : 401 sans jeton, 403 pour les autres rôles", async () => {
    expect((await appeler('GET', '/assujettis')).status).toBe(401)
    expect((await appeler('GET', '/assujettis', { jeton: 'pas.un-jeton' })).status).toBe(401)
    for (const email of [DECLARANT, MAGISTRAT, ADMIN])
      expect((await appeler('GET', '/assujettis', { jeton: jeton(email) })).status).toBe(403)
    const expire = jetonMaquette({ email: TUTELLE, role: 'AUTORITE_TUTELLE', ressort: null }, Date.now() - 16 * 60_000)
    expect((await appeler('GET', '/assujettis', { jeton: expire })).status).toBe(401)

    const { status, corps } = await appeler('GET', '/assujettis', { jeton: jeton(TUTELLE) })
    expect(status).toBe(200)
    expect(corps).toHaveLength(8)
  })

  it('données fictives uniquement : CIN « ZZ », courriels du domaine réservé, liste validée', () => {
    const liste = donnees.assujettis()
    expect(new Set(liste.map((a) => a.cin)).size).toBe(liste.length)
    for (const a of liste) {
      expect(a.cin).toMatch(/^ZZ\d{6}$/)
      expect(a.email).toMatch(/^[a-z-]+\.[a-z-]+@dop-demo\.test$/)
      expect(a.importedBy).toBe(TUTELLE)
      expect(a.statutListe).toBe('VALIDEE')
    }
  })

  it("échéances et situations calculées comme assujettis-service (3 mois, seuil de 30 jours)", () => {
    const liste = donnees.assujettis(new Date('2026-12-10T08:00:00Z'))
    const parNom = (nom: string) => liste.find((a) => a.nom === nom) as AssujettiResponse
    expect(parNom('ALAMI')).toMatchObject({
      dateEntreeFonction: '2026-05-24', echeanceDeclaration: '2026-08-24', joursRestants: -108,
      statutEcheance: 'DEPASSEE', conformite: 'DEPOSEE', libelleConformite: 'Déclaration déposée',
      echeanceRenouvellement: '2029-02-28',
    })
    expect(parNom('ALAMI').dernierNumeroDepot).toMatch(/^DOP-2026-\d{6}$/)
    expect(parNom('BENNANI')).toMatchObject({ statutEcheance: 'PROCHE', conformite: 'EN_ATTENTE', dernierDepotLe: null })
    expect(parNom('DAOUDI')).toMatchObject({ statutEcheance: 'A_VENIR', conformite: 'EN_ATTENTE' })
    expect(parNom('CHERKAOUI')).toMatchObject({ statutEcheance: 'DEPASSEE', conformite: 'EN_RETARD',
      libelleConformite: 'Non déposée, délai dépassé' })
    // toutes les situations sont représentées, quelle que soit la date du jour
    for (const jour of ['2026-01-31', '2026-02-28', '2026-07-15', '2028-02-29']) {
      const l = donnees.assujettis(new Date(`${jour}T12:00:00Z`))
      expect(new Set(l.map((a) => a.statutEcheance))).toEqual(new Set(['A_VENIR', 'PROCHE', 'DEPASSEE']))
      expect(l.filter((a) => a.conformite === 'DEPOSEE')).toHaveLength(3)
      expect(l.filter((a) => a.conformite === 'EN_RETARD')).toHaveLength(2)
      for (const a of l) {
        const jours = (Date.parse(a.echeanceDeclaration) - Date.parse(`${jour}T00:00:00Z`)) / 86_400_000
        expect(a.joursRestants).toBe(jours)
      }
    }
  })

  it('filtre par catégorie, indicateur de conformité et historique des listes', async () => {
    const t = jeton(TUTELLE)
    const fonctionnaires = await appeler('GET', '/assujettis?categorie=FONCTIONNAIRE_ETAT', { jeton: t })
    expect((fonctionnaires.corps as AssujettiResponse[]).map((a) => a.nom)).toEqual(['ALAMI', 'BENNANI', 'GUERRAOUI'])
    expect((await appeler('GET', '/assujettis/conformite', { jeton: t })).corps)
      .toEqual({ total: 8, deposees: 3, enAttente: 3, enRetard: 2, tauxDepot: 38 })
    const historique = await appeler('GET', '/assujettis/imports', { jeton: t })
    expect(historique.corps).toMatchObject([{ importId: 1, totalLignes: 8, statut: 'VALIDEE', valideePar: TUTELLE }])
    expect((await appeler('GET', '/assujettis/conformite', { jeton: jeton(ADMIN) })).status).toBe(403)
  })

  it('tableau de bord : toute la liste pour la tutelle, la juridiction du magistrat, 403 sinon', async () => {
    const tutelle = (await appeler('GET', '/assujettis/tableau-de-bord', { jeton: jeton(TUTELLE) }))
      .corps as TableauDeBordResponse
    expect(tutelle.ressort).toBeNull()
    expect(tutelle.global).toMatchObject({ libelle: 'Ensemble', assujettis: 8, deposees: 3, defaillants: 2, tauxDepot: 38 })
    expect(tutelle.parCategorie).toHaveLength(5)
    expect(tutelle.parCategorie.reduce((n, l) => n + l.assujettis, 0)).toBe(8)

    const magistrat = (await appeler('GET', '/assujettis/tableau-de-bord', { jeton: jeton(MAGISTRAT) }))
      .corps as TableauDeBordResponse
    expect(magistrat).toMatchObject({ ressort: 'CRC_RABAT', libelleRessort: 'Cour régionale des comptes de Rabat' })
    expect(magistrat.global.assujettis).toBe(3)

    const sansRessort = jetonMaquette({ email: `juge@${donnees.DOMAINE}`, role: 'MAGISTRAT', ressort: null })
    const refus = await appeler('GET', '/assujettis/tableau-de-bord', { jeton: sansRessort })
    expect(refus.status).toBe(403)
    expect((refus.corps as { error: string }).error).toMatch(/Aucun ressort/)
    expect((await appeler('GET', '/assujettis/tableau-de-bord', { jeton: jeton(DECLARANT) })).status).toBe(403)
  })
})

describe("Maquettes des espaces de chaque rôle (S85)", () => {
  it('déclarant : sa situation et ses déclarations, réservées au rôle DECLARANT', async () => {
    expect((await appeler('GET', '/assujettis/me/verification')).status).toBe(401)
    expect((await appeler('GET', '/declarations', { jeton: jeton(TUTELLE) })).status).toBe(403)

    const situation = await appeler('GET', '/assujettis/me/verification', { jeton: jeton(DECLARANT) })
    expect(situation.status).toBe(200)
    expect(situation.corps).toMatchObject({ assujetti: true, depotAutorise: true, statutEcheance: 'PROCHE', ressort: 'CRC_RABAT' })

    const liste = await appeler('GET', '/declarations', { jeton: jeton(DECLARANT) })
    expect((liste.corps as DeclarationResponse[]).map((d) => [d.id, d.type, d.statut])).toEqual([
      [41, 'INITIALE', 'SOUMISE'],
      [57, 'RENOUVELLEMENT', 'BROUILLON'],
    ])
  })

  it('magistrat : dossiers de sa juridiction, filtrables par statut ; 403 sans juridiction ou pour un autre rôle', async () => {
    expect((await appeler('GET', '/workflow/dossiers', { jeton: jeton(DECLARANT) })).status).toBe(403)
    const sansRessort = jetonMaquette({ email: `magistrat2@${donnees.DOMAINE}`, role: 'MAGISTRAT', ressort: null })
    expect((await appeler('GET', '/workflow/dossiers', { jeton: sansRessort })).status).toBe(403)

    const page = (await appeler('GET', '/workflow/dossiers', { jeton: jeton(MAGISTRAT) })).corps as PageDossiers
    expect(page.total).toBe(3)
    expect(page.dossiers.every((d) => d.ressort === 'CRC_RABAT' && d.declarantEmail.endsWith(`@${donnees.DOMAINE}`))).toBe(true)

    const ouverts = (await appeler('GET', '/workflow/dossiers?statut=OUVERT', { jeton: jeton(MAGISTRAT) })).corps as PageDossiers
    expect(ouverts.dossiers.map((d) => d.id)).toEqual([103])

    // S35 : par score de risque décroissant, le dossier sans score (rapprochement en cours) à la fin
    const parRisque = (await appeler('GET', '/workflow/dossiers?tri=risque', { jeton: jeton(MAGISTRAT) })).corps as PageDossiers
    expect(parRisque.dossiers.map((d) => d.scoreRisque)).toEqual([78, 9, null])
  })

  it("administrateur : comptes (inscriptions comprises) et journal d'audit chaîné, filtrable", async () => {
    expect((await appeler('GET', '/auth/users', { jeton: jeton(TUTELLE) })).status).toBe(403)
    expect((await appeler('GET', '/audit/events', { jeton: jeton(MAGISTRAT) })).status).toBe(403)

    const email = `inscrit@${donnees.DOMAINE}`
    await appeler('POST', '/auth/register', { corps: { email, password: 'MotDePasse-1' } })
    const comptes = (await appeler('GET', '/auth/users', { jeton: jeton(ADMIN) })).corps as UserResponse[]
    expect(comptes.map((c) => c.email)).toEqual([DECLARANT, TUTELLE, MAGISTRAT, ADMIN, email])
    expect(comptes.filter((c) => c.mfaActif).map((c) => c.role)).toEqual(['MAGISTRAT', 'ADMIN'])

    const evenements = (await appeler('GET', '/audit/events', { jeton: jeton(ADMIN) })).corps as AuditEventResponse[]
    expect(evenements.map((e) => e.sequence)).toEqual([6, 5, 4, 3, 2, 1])
    const chronologique = [...evenements].reverse()
    chronologique.slice(1).forEach((e, i) => expect(e.previousHash).toBe(chronologique[i].hash))
    expect((await appeler('GET', '/audit/events/verify', { jeton: jeton(ADMIN) })).corps)
      .toEqual({ valid: true, checked: 6, firstBrokenSequence: null, reason: null, headHash: evenements[0].hash })

    const filtres = (await appeler('GET', '/audit/events?actor=DECLARANT&action=login', { jeton: jeton(ADMIN) }))
      .corps as AuditEventResponse[]
    expect(filtres.map((e) => [e.actor, e.action])).toEqual([[DECLARANT, 'LOGIN']])
  })
})

describe('Maquette de la cloche des notifications (S83)', () => {
  it('aucune notification pour un utilisateur connecté, 401 sans jeton', async () => {
    expect(await appeler('GET', '/notification/mes-notifications/non-lues', { jeton: jeton(DECLARANT) }))
      .toEqual({ status: 200, corps: { nombre: 0 } })
    expect(await appeler('GET', '/notification/mes-notifications?limite=50', { jeton: jeton(MAGISTRAT) }))
      .toEqual({ status: 200, corps: [] })
    expect((await appeler('GET', '/notification/mes-notifications/non-lues')).status).toBe(401)
  })
})

describe("Maquettes branchées sur le client de l'API (S83)", () => {
  it('login, register et listerAssujettis passent par /api et donnent les erreurs attendues', async () => {
    const appels = brancherMaquettes()
    const reponse = await login({ email: TUTELLE, password: donnees.MOT_DE_PASSE_DEMO })
    expect(readAccessToken(reponse.accessToken ?? '')?.role).toBe('AUTORITE_TUTELLE')

    await expect(register({ email: DECLARANT, password: 'MotDePasse-1' })).rejects.toMatchObject({
      kind: 'client', status: 409, message: 'Inscription impossible avec cet email',
    })
    await expect(login({ email: TUTELLE, password: 'faux-mot-de-passe' })).rejects.toBeInstanceOf(ApiError)

    setTokenProvider(() => reponse.accessToken ?? null)
    expect(await listerAssujettis()).toHaveLength(8)
    expect(appels).toEqual([
      'POST /api/auth/login', 'POST /api/auth/register', 'POST /api/auth/login', 'GET /api/assujettis',
    ])
  })

  it("parcours à l'écran : connexion de l'autorité de tutelle puis liste des assujettis", async () => {
    brancherMaquettes()
    const router = createMemoryRouter(
      [
        { path: '/connexion', element: <Login /> },
        { path: '/assujettis', element: <Assujettis /> },
      ],
      { initialEntries: [{ pathname: '/connexion', state: { from: '/assujettis' } }] },
    )
    render(
      <AuthProvider>
        <RouterProvider router={router} />
      </AuthProvider>,
    )
    fireEvent.change(screen.getByLabelText('Adresse e-mail'), { target: { value: TUTELLE } })
    fireEvent.change(screen.getByLabelText('Mot de passe'), { target: { value: donnees.MOT_DE_PASSE_DEMO } })
    fireEvent.click(screen.getByRole('button', { name: 'Se connecter' }))

    const tableau = await screen.findByRole('table', { name: '8 assujetti(s) affiché(s)' })
    expect(within(tableau).getByText('ALAMI Karim')).toBeDefined()
    expect(await screen.findByText('38 %')).toBeDefined()
    expect(await screen.findByText('liste-assujettis-demo.csv')).toBeDefined()
  })
})
