import { fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import type { DossierResponse, EcartRapprochement, RapprochementResponse, RisqueDeclaration } from '../../api/types'
import { brouillon } from '../../test/declarations'
import { mockApi } from '../../test/helpers'
import DossierDetail from './DossierDetail'
import Dossiers from './Dossiers'

function dossier(surcharges: Partial<DossierResponse> = {}): DossierResponse {
  return {
    id: 5,
    declarationId: 7,
    numeroDepot: 'DOP-2026-000007',
    typeDeclaration: 'INITIALE',
    anneeReference: 2026,
    declarantEmail: 'sara@test.ma',
    categorieAssujetti: null,
    ressort: 'CRC_RABAT',
    libelleRessort: 'Cour régionale des comptes de Rabat',
    statut: 'OUVERT',
    libelleStatut: 'Ouvert',
    soumiseLe: '2026-12-01T10:00:00Z',
    ouvertLe: '2026-12-01T10:00:01Z',
    examinateur: null,
    examenDebuteLe: null,
    clotureLe: null,
    cloturePar: null,
    motifCloture: null,
    transmisLe: null,
    transmisPar: null,
    motifTransmission: null,
    misAJourLe: '2026-12-01T10:00:01Z',
    version: 0,
    observations: [],
    ...surcharges,
  }
}

const examen = {
  declaration: brouillon({ statut: 'SOUMISE', anneeReference: 2026 }),
  declarantEmail: 'sara@test.ma',
  biensImmobiliers: [{ id: 1, adresse: '12 rue des Orangers, Rabat', superficie: 120, valeur: 1500000, modeAcquisition: 'ACHAT' }],
  biensMobiliers: { biens: [], total: 0 },
  revenus: { revenus: [], total: 0 },
  beneficiaires: [],
}

// S31 à S33 : rapprochement avec les administrations
const EN_ATTENTE: RapprochementResponse = { effectue: false, effectueLe: null, sources: [], nombreEcarts: 0, aExaminer: 0, ecarts: [] }

function ecart(surcharges: Partial<EcartRapprochement> = {}): EcartRapprochement {
  return {
    id: 11,
    source: 'ANCFCC',
    libelleSource: 'Agence nationale de la conservation foncière',
    type: 'BIEN_IMMOBILIER_NON_DECLARE',
    libelleType: 'Bien immobilier non déclaré',
    correspondance: 'CIN',
    libelleCorrespondance: 'Par le CIN',
    reference: 'Titre foncier 48213/07',
    detail: 'Terrain de 450 m² à Témara, acquis le 14/03/2024 (titre foncier 48213/07). Aucun bien immobilier de la déclaration ne correspond.',
    statut: 'A_EXAMINER',
    libelleStatut: 'À examiner',
    decideLe: null,
    decidePar: null,
    decisions: [],
    ...surcharges,
  }
}

function rapprochement(ecarts: EcartRapprochement[]): RapprochementResponse {
  return {
    effectue: true,
    effectueLe: '2026-12-01T10:00:05Z',
    sources: [
      { code: 'DGI', libelle: 'Direction générale des impôts' },
      { code: 'ANCFCC', libelle: 'Agence nationale de la conservation foncière' },
      { code: 'NARSA', libelle: 'Agence nationale de la sécurité routière' },
    ],
    nombreEcarts: ecarts.length,
    aExaminer: ecarts.filter((e) => e.statut === 'A_EXAMINER').length,
    ecarts,
  }
}

const REVENUS = ecart({
  id: 13,
  source: 'DGI',
  type: 'REVENUS_SOUS_DECLARES',
  reference: 'Revenus 2025',
  detail: 'Revenus imposables 2025 connus de la DGI : 420 000 MAD. Revenus déclarés pour cette année : 300 000 MAD.',
})

/** Carte d'un écart, trouvée par son titre. */
async function carteEcart(titre: string): Promise<HTMLElement> {
  return (await screen.findByRole('heading', { name: titre })).closest('section') as HTMLElement
}

/** Réponses communes de la vue détaillée : déclaration, pièces, rapprochement et historique (rechargé après chaque action). */
function routesDetail(d: DossierResponse, extra: Parameters<typeof mockApi>[0] = {}) {
  const historique = Array.from({ length: 4 }, () => ({ status: 200, body: [{ ancienStatut: null, nouveauStatut: 'OUVERT', acteur: 'systeme', survenueLe: '2026-12-01T10:00:01Z', libelle: 'Dossier ouvert' }] }))
  return mockApi({
    'GET /workflow/dossiers/5': [{ status: 200, body: d }],
    'GET /declarations/examen/7': [{ status: 200, body: examen }],
    'GET /document/examen/declarations/7/pieces': [
      { status: 200, body: [{ id: 'p1', nomFichier: 'titre.pdf', typeMime: 'application/pdf', taille: 2048, empreinteSha256: 'x', deposeeLe: '2026-11-30T09:00:00Z' }] },
    ],
    'GET /workflow/dossiers/5/historique': historique,
    'GET /workflow/dossiers/5/rapprochement': [{ status: 200, body: EN_ATTENTE }],
    ...extra,
  })
}

function afficherDetail() {
  return render(
    <MemoryRouter initialEntries={['/dossiers/5']}>
      <Routes>
        <Route path="/dossiers/:id" element={<DossierDetail />} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('Espace magistrat : liste', () => {
  it('liste les dossiers du ressort et filtre par statut', async () => {
    const appels = mockApi({
      'GET /workflow/dossiers?page=0&taille=20': [{ status: 200, body: { dossiers: [dossier()], page: 0, taille: 20, total: 1 } }],
      'GET /workflow/dossiers?statut=MISE_EN_DEMEURE&page=0&taille=20': [{ status: 200, body: { dossiers: [], page: 0, taille: 20, total: 0 } }],
    })
    render(<Dossiers />)
    expect((await screen.findByRole('link', { name: 'Ouvrir' })).getAttribute('href')).toBe('#/dossiers/5')
    expect(screen.getByText('DOP-2026-000007')).toBeDefined()
    expect(within(screen.getByRole('table')).getByText('À examiner')).toBeDefined()
    fireEvent.change(screen.getByLabelText('Statut du dossier'), { target: { value: 'MISE_EN_DEMEURE' } })
    expect(await screen.findByText('Aucun dossier pour ce filtre.')).toBeDefined()
    expect(appels.map((a) => a.path)).toContain('/workflow/dossiers?statut=MISE_EN_DEMEURE&page=0&taille=20')
  })
})

describe('Espace magistrat : écarts dans la liste (S32)', () => {
  it('indique les écarts à examiner, ou que le rapprochement est en cours', async () => {
    mockApi({
      'GET /workflow/dossiers?page=0&taille=20': [
        {
          status: 200,
          body: {
            dossiers: [dossier({ ecartsAExaminer: 2 }), dossier({ id: 6, numeroDepot: 'DOP-2026-000008', ecartsAExaminer: null }), dossier({ id: 7, numeroDepot: 'DOP-2026-000009', ecartsAExaminer: 0 })],
            page: 0,
            taille: 20,
            total: 3,
          },
        },
      ],
    })
    render(<Dossiers />)
    const ligne = (numero: string) => within(screen.getByText(numero).closest('tr') as HTMLElement)
    expect(await screen.findByRole('columnheader', { name: 'Écarts à examiner' })).toBeDefined()
    expect(ligne('DOP-2026-000007').getByText('2 à examiner')).toBeDefined()
    expect(ligne('DOP-2026-000008').getByText('Rapprochement en cours')).toBeDefined()
    expect(ligne('DOP-2026-000009').getByText('Aucun')).toBeDefined()
  })
})

describe('Espace magistrat : score de risque dans la liste et tri par risque (S35)', () => {
  it('affiche le score de chaque dossier et trie les dossiers par score décroissant', async () => {
    const page = (dossiers: DossierResponse[]) => ({ dossiers, page: 0, taille: 20, total: dossiers.length })
    const eleve = dossier({ scoreRisque: 82, niveauRisque: 'ELEVE' })
    const sansScore = dossier({ id: 6, numeroDepot: 'DOP-2026-000008', scoreRisque: null, niveauRisque: null })
    const faible = dossier({ id: 7, numeroDepot: 'DOP-2026-000009', scoreRisque: 9, niveauRisque: 'FAIBLE' })
    const appels = mockApi({
      'GET /workflow/dossiers?page=0&taille=20': [{ status: 200, body: page([sansScore, faible, eleve]) }],
      'GET /workflow/dossiers?tri=risque&page=0&taille=20': [{ status: 200, body: page([eleve, faible, sansScore]) }],
    })
    render(<Dossiers />)
    const ligne = (numero: string) => within(screen.getByText(numero).closest('tr') as HTMLElement)
    expect(await screen.findByRole('columnheader', { name: 'Risque' })).toBeDefined()
    expect(ligne('DOP-2026-000007').getByText('Élevé : 82/100')).toBeDefined()
    expect(ligne('DOP-2026-000009').getByText('Faible : 9/100')).toBeDefined()
    expect(ligne('DOP-2026-000008').getByText('Non calculé')).toBeDefined()
    expect(screen.getByRole('columnheader', { name: 'Déposée le' }).getAttribute('aria-sort')).toBe('descending')

    fireEvent.change(screen.getByLabelText('Trier par'), { target: { value: 'risque' } })
    expect(await screen.findByRole('columnheader', { name: 'Risque' })).toBeDefined()
    await vi.waitFor(() => expect(screen.getByRole('columnheader', { name: 'Risque' }).getAttribute('aria-sort')).toBe('descending'))
    expect(appels.map((a) => a.path)).toContain('/workflow/dossiers?tri=risque&page=0&taille=20')
    const numeros = screen.getAllByRole('row').slice(1).map((r) => within(r).getAllByRole('cell')[0].textContent)
    expect(numeros).toEqual(['DOP-2026-000007', 'DOP-2026-000009', 'DOP-2026-000008'])
    expect(screen.getByRole('columnheader', { name: 'Déposée le' }).getAttribute('aria-sort')).toBeNull()
  })
})

const RISQUE: RisqueDeclaration = {
  score: 82,
  niveau: 'ELEVE',
  libelleNiveau: 'Élevé',
  modele: 'dop-risque-1',
  facteurs: [
    { code: 'ECARTS_IMMOBILIERS', libelle: '', valeur: 1, part: 55 },
    { code: 'PATRIMOINE_SUR_REVENUS', libelle: '', valeur: 6.36, part: 30 },
    { code: 'DEPOT_HORS_DELAI', libelle: '', valeur: 1, part: 15 },
  ],
}

describe('Espace magistrat : score de risque et ses facteurs (S34, S36)', () => {
  it('affiche le score, son niveau et les facteurs principaux, du plus fort au plus faible', async () => {
    routesDetail(dossier(), { 'GET /workflow/dossiers/5/rapprochement': [{ status: 200, body: { ...rapprochement([ecart()]), risque: RISQUE } }] })
    afficherDetail()
    const carte = (await screen.findByRole('heading', { name: 'Score de risque' })).closest('section') as HTMLElement
    expect(within(carte).getByText('82/100')).toBeDefined()
    expect(within(carte).getByText('Élevé')).toBeDefined()
    expect(within(carte).getByText(/Calculé par le modèle dop-risque-1, entraîné sur des données synthétiques/)).toBeDefined()
    expect(within(carte).getByRole('heading', { name: 'Facteurs principaux' })).toBeDefined()
    const facteurs = within(carte).getAllByRole('listitem').map((li) => li.textContent)
    expect(facteurs).toEqual([
      "Titres fonciers connus de l'ANCFCC et absents de la déclaration : 1 titre(s) foncier(s) sans bien déclaré correspondant (55 % de la hausse du score).",
      'Patrimoine élevé au regard des revenus déclarés : patrimoine déclaré égal à 6,4 années de revenus (30 % de la hausse du score).',
      "Déclaration déposée après l'échéance : déclaration déposée après l'échéance légale (15 % de la hausse du score).",
    ])
    expect(within(carte).getByText("Titres fonciers connus de l'ANCFCC et absents de la déclaration").tagName).toBe('STRONG')
  })

  it('un score sans facteur le dit ; sans score, rien n’est affiché', async () => {
    routesDetail(dossier(), {
      'GET /workflow/dossiers/5/rapprochement': [{ status: 200, body: { ...rapprochement([]), risque: { ...RISQUE, score: 4, niveau: 'FAIBLE', facteurs: [] } } }],
    })
    const { unmount } = afficherDetail()
    expect(await screen.findByText('4/100')).toBeDefined()
    expect(screen.getByText('Faible')).toBeDefined()
    expect(screen.getByText(/Aucun facteur ne relève le score/)).toBeDefined()
    unmount()

    routesDetail(dossier(), { 'GET /workflow/dossiers/5/rapprochement': [{ status: 200, body: rapprochement([]) }] })
    afficherDetail()
    expect(await screen.findByText(/Aucun écart : la déclaration concorde/)).toBeDefined()
    expect(screen.queryByRole('heading', { name: 'Score de risque' })).toBeNull()
  })
})

describe('Espace magistrat : rapprochement avec les administrations (S31 à S33)', () => {
  it('rapprochement en cours : « Actualiser » recharge le résultat', async () => {
    routesDetail(dossier(), { 'GET /workflow/dossiers/5/rapprochement': [{ status: 200, body: EN_ATTENTE }, { status: 200, body: rapprochement([]) }] })
    afficherDetail()
    expect(await screen.findByText(/Rapprochement en cours : la déclaration est comparée/)).toBeDefined()
    fireEvent.click(screen.getByRole('button', { name: 'Actualiser' }))
    expect(await screen.findByText('Aucun écart : la déclaration concorde avec les données des administrations interrogées.')).toBeDefined()
    expect(
      screen.getByText(/^Rapprochement effectué le .+ avec : Direction générale des impôts \(DGI\), Agence nationale de la conservation foncière \(ANCFCC\), Agence nationale de la sécurité routière \(NARSA\)\.$/),
    ).toBeDefined()
  })

  it('affiche chaque écart et son détail ; la qualification attend l’ouverture de l’examen', async () => {
    routesDetail(dossier(), {
      'GET /workflow/dossiers/5/rapprochement': [{ status: 200, body: rapprochement([ecart(), REVENUS]) }],
      'POST /workflow/dossiers/5/examen': [{ status: 200, body: dossier({ statut: 'EN_EXAMEN', examinateur: 'juge@test.ma', examenDebuteLe: '2026-12-10T08:00:00Z' }) }],
    })
    afficherDetail()
    expect(await screen.findByText('2 écart(s) détecté(s), dont 2 à examiner.')).toBeDefined()
    const terrain = await carteEcart('Écart n° 11 : Bien immobilier non déclaré')
    expect(within(terrain).getByText(/Terrain de 450 m² à Témara/)).toBeDefined()
    expect(within(terrain).getByText('Agence nationale de la conservation foncière (ANCFCC)')).toBeDefined()
    expect(within(terrain).getByText('Titre foncier 48213/07')).toBeDefined()
    expect(within(terrain).getByText('Par le CIN')).toBeDefined()
    expect(within(terrain).getByText('À examiner')).toBeDefined()
    const revenus = await carteEcart("Écart n° 13 : Revenus inférieurs à ceux connus de l'administration fiscale")
    expect(within(revenus).getByText(/420 000 MAD/)).toBeDefined()
    expect(screen.getByText("Ouvrez l'examen du dossier pour qualifier les écarts.")).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Enregistrer la décision' })).toBeNull()

    fireEvent.click(screen.getByRole('button', { name: "Ouvrir l'examen" }))
    expect(await screen.findAllByRole('heading', { name: "Qualifier l'écart" })).toHaveLength(2)
    expect(screen.queryByText("Ouvrez l'examen du dossier pour qualifier les écarts.")).toBeNull()
  })

  it('qualifie un écart en faux positif avec son motif ; décision affichée, historique rechargé', async () => {
    const homonyme = ecart({
      id: 12,
      correspondance: 'NOM',
      libelleCorrespondance: 'Par le nom seul (homonymie possible)',
      reference: 'Titre foncier 5120/12',
      detail: 'Villa de 300 m² à Kénitra, acquise le 01/09/1998 (titre foncier 5120/12).',
    })
    const motif = 'Homonyme : le titre appartient à une autre personne (CIN différent au registre de Kénitra).'
    const appels = routesDetail(dossier({ statut: 'EN_EXAMEN' }), {
      'GET /workflow/dossiers/5/rapprochement': [{ status: 200, body: rapprochement([homonyme]) }],
      'POST /workflow/dossiers/5/ecarts/12/decision': [
        {
          status: 200,
          body: rapprochement([
            {
              ...homonyme,
              statut: 'FAUX_POSITIF',
              libelleStatut: 'Faux positif',
              decideLe: '2026-12-10T09:00:00Z',
              decidePar: 'juge@test.ma',
              decisions: [{ decision: 'FAUX_POSITIF', libelleDecision: 'Faux positif', motif, magistrat: 'juge@test.ma', decideLe: '2026-12-10T09:00:00Z' }],
            },
          ]),
        },
      ],
    })
    afficherDetail()
    const carte = await carteEcart('Écart n° 12 : Bien immobilier non déclaré')
    expect(within(carte).getByText(/rattachée à l'agent par son nom seul/)).toBeDefined()

    fireEvent.click(within(carte).getByRole('button', { name: 'Enregistrer la décision' }))
    expect(await within(carte).findByText('Choisissez une décision : faux positif ou confirmé.')).toBeDefined()
    expect(within(carte).getByText('Saisissez au moins 3 caractères.')).toBeDefined()
    expect(appels.some((a) => a.method === 'POST')).toBe(false)

    fireEvent.change(within(carte).getByLabelText('Décision'), { target: { value: 'FAUX_POSITIF' } })
    fireEvent.change(within(carte).getByLabelText('Motif de la décision'), { target: { value: `  ${motif} ` } })
    fireEvent.click(within(carte).getByRole('button', { name: 'Enregistrer la décision' }))
    expect(await within(carte).findByRole('heading', { name: 'Revoir la qualification' })).toBeDefined()
    expect(appels.find((a) => a.method === 'POST')?.body).toEqual({ decision: 'FAUX_POSITIF', motif })
    expect(within(carte).getByText(motif)).toBeDefined()
    expect(within(carte).getByText(/, le .+ par juge@test\.ma$/)).toBeDefined()
    expect((within(carte).getByLabelText('Décision') as HTMLSelectElement).value).toBe('')
    expect(screen.getByText('1 écart(s) détecté(s), dont 0 à examiner.')).toBeDefined()
    await vi.waitFor(() => expect(appels.filter((a) => a.path === '/workflow/dossiers/5/historique')).toHaveLength(2))
  })

  it('affiche le refus du serveur', async () => {
    routesDetail(dossier({ statut: 'REPONSE_RECUE' }), {
      'GET /workflow/dossiers/5/rapprochement': [{ status: 200, body: rapprochement([REVENUS]) }],
      'POST /workflow/dossiers/5/ecarts/13/decision': [{ status: 409, body: { error: 'Enregistrement concurrent : recommencer' } }],
    })
    afficherDetail()
    const carte = await carteEcart("Écart n° 13 : Revenus inférieurs à ceux connus de l'administration fiscale")
    fireEvent.change(within(carte).getByLabelText('Décision'), { target: { value: 'CONFIRME' } })
    fireEvent.change(within(carte).getByLabelText('Motif de la décision'), { target: { value: 'Revenus fonciers non déclarés.' } })
    fireEvent.click(within(carte).getByRole('button', { name: 'Enregistrer la décision' }))
    expect(await within(carte).findByText('Enregistrement concurrent : recommencer')).toBeDefined()
    expect((within(carte).getByLabelText('Motif de la décision') as HTMLTextAreaElement).value).toBe('Revenus fonciers non déclarés.')
  })

  it('dossier clôturé : écarts et décisions en lecture seule', async () => {
    routesDetail(dossier({ statut: 'CLOTURE', clotureLe: '2026-12-10T09:00:00Z', cloturePar: 'juge@test.ma', motifCloture: 'Écart confirmé, transmis.' }), {
      'GET /workflow/dossiers/5/rapprochement': [
        {
          status: 200,
          body: rapprochement([
            {
              ...REVENUS,
              statut: 'CONFIRME',
              libelleStatut: 'Confirmé',
              decisions: [{ decision: 'CONFIRME', libelleDecision: 'Confirmé', motif: 'Revenus fonciers non déclarés.', magistrat: 'juge@test.ma', decideLe: '2026-12-09T09:00:00Z' }],
            },
          ]),
        },
      ],
    })
    afficherDetail()
    expect(await screen.findByText('Dossier définitif : la qualification des écarts ne peut plus être modifiée.')).toBeDefined()
    const carte = await carteEcart("Écart n° 13 : Revenus inférieurs à ceux connus de l'administration fiscale")
    expect(within(carte).getAllByText('Confirmé')).toHaveLength(2)      // qualification et décision
    expect(within(carte).getByText('Revenus fonciers non déclarés.')).toBeDefined()
    expect(screen.queryByRole('button', { name: 'Enregistrer la décision' })).toBeNull()
  })
})

describe('Espace magistrat : dossier', () => {
  it('affiche la déclaration et les pièces, puis ouvre l’examen', async () => {
    routesDetail(dossier(), {
      'POST /workflow/dossiers/5/examen': [{ status: 200, body: dossier({ statut: 'EN_EXAMEN', examinateur: 'juge@test.ma', examenDebuteLe: '2026-12-10T08:00:00Z' }) }],
    })
    afficherDetail()
    expect(await screen.findByText('12 rue des Orangers, Rabat')).toBeDefined()
    expect(await screen.findByText('titre.pdf')).toBeDefined()
    expect(screen.getByText('Aucun bien mobilier déclaré.')).toBeDefined()
    fireEvent.click(screen.getByRole('button', { name: "Ouvrir l'examen" }))
    expect(await screen.findByRole('heading', { name: 'Émettre une observation' })).toBeDefined()
    expect(screen.getByText(/juge@test.ma/)).toBeDefined()
  })

  it('une observation trop courte n’est pas envoyée ; une observation valide l’est', async () => {
    const appels = routesDetail(dossier({ statut: 'EN_EXAMEN' }), {
      'POST /workflow/dossiers/5/observations': [
        {
          status: 200,
          body: dossier({
            statut: 'OBSERVATION_EMISE',
            observations: [
              { id: 1, texte: 'Justifiez l’origine du bien de Rabat.', auteur: 'juge@test.ma', emiseLe: '2026-12-10T08:00:00Z', delaiJours: 60, echeance: '2027-02-08', enAttente: true, reponse: null, repondueLe: null, horsDelai: null, miseEnDemeureLe: null, echeanceRegularisation: null },
            ],
          }),
        },
      ],
    })
    afficherDetail()
    const champ = await screen.findByLabelText('Observation adressée au déclarant')
    fireEvent.change(champ, { target: { value: 'ok' } })
    fireEvent.click(screen.getByRole('button', { name: "Envoyer l'observation" }))
    expect(await screen.findByText('Saisissez au moins 3 caractères.')).toBeDefined()
    expect(appels.some((a) => a.method === 'POST')).toBe(false)

    fireEvent.change(champ, { target: { value: 'Justifiez l’origine du bien de Rabat.' } })
    fireEvent.click(screen.getByRole('button', { name: "Envoyer l'observation" }))
    expect(await screen.findByText(/Une observation attend la réponse du déclarant/)).toBeDefined()
    expect(appels.find((a) => a.method === 'POST')?.body).toEqual({ texte: 'Justifiez l’origine du bien de Rabat.' })
    expect(screen.getByText('En attente de réponse')).toBeDefined()
  })

  it('la clôture demande une confirmation', async () => {
    const appels = routesDetail(dossier({ statut: 'REPONSE_RECUE' }), {
      'POST /workflow/dossiers/5/cloture': [
        { status: 200, body: dossier({ statut: 'CLOTURE', clotureLe: '2026-12-10T09:00:00Z', cloturePar: 'juge@test.ma', motifCloture: 'Réponse satisfaisante.' }) },
      ],
    })
    afficherDetail()
    fireEvent.change(await screen.findByLabelText("Conclusion de l'examen"), { target: { value: 'Réponse satisfaisante.' } })
    fireEvent.click(screen.getByRole('button', { name: 'Clôturer' }))
    expect(appels.some((a) => a.path.endsWith('/cloture'))).toBe(false)
    fireEvent.click(screen.getByRole('button', { name: 'Confirmer' }))
    expect(await screen.findByText('Dossier clôturé')).toBeDefined()
    expect(screen.getByText(/Réponse satisfaisante\./)).toBeDefined()
  })

  it('affiche le refus du serveur pour une transmission au parquet prématurée', async () => {
    routesDetail(
      dossier({
        statut: 'MISE_EN_DEMEURE',
        observations: [
          { id: 1, texte: 'Justifiez.', auteur: 'juge@test.ma', emiseLe: '2026-09-01T08:00:00Z', delaiJours: 60, echeance: '2026-10-31', enAttente: true, reponse: null, repondueLe: null, horsDelai: null, miseEnDemeureLe: '2026-11-01T02:00:00Z', echeanceRegularisation: '2026-12-31' },
        ],
      }),
      {
        'POST /workflow/dossiers/5/transmission-parquet': [
          { status: 409, body: { error: "Le déclarant peut régulariser jusqu'au 2026-12-31" } },
        ],
      },
    )
    afficherDetail()
    expect(await screen.findByText(/Il peut régulariser jusqu'au/)).toBeDefined()
    fireEvent.change(screen.getByLabelText('Motif de la transmission'), { target: { value: 'Aucune régularisation.' } })
    fireEvent.click(screen.getByRole('button', { name: 'Transmettre au parquet' }))
    fireEvent.click(screen.getByRole('button', { name: 'Confirmer' }))
    expect(await screen.findByText("Le déclarant peut régulariser jusqu'au 2026-12-31")).toBeDefined()
  })

  it('télécharge une pièce par le chemin réservé au magistrat', async () => {
    const appels = routesDetail(dossier({ statut: 'EN_EXAMEN' }), {
      'GET /document/examen/declarations/7/pieces/p1': [
        { status: 200, body: new Blob(['%PDF-1.7'], { type: 'application/pdf' }), headers: { 'Content-Disposition': 'attachment; filename="titre.pdf"' } },
      ],
    })
    vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: vi.fn(() => 'blob:x'), revokeObjectURL: vi.fn() }))
    const clics: string[] = []
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      clics.push(this.download)
    })
    afficherDetail()
    const ligne = (await screen.findByText('titre.pdf')).closest('tr') as HTMLElement
    fireEvent.click(within(ligne).getByRole('button', { name: 'Télécharger' }))
    await vi.waitFor(() => expect(clics).toEqual(['titre.pdf']))
    expect(appels.some((a) => a.path === '/document/examen/declarations/7/pieces/p1')).toBe(true)
  })
})
