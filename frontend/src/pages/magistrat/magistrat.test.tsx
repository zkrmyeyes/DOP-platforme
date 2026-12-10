import { fireEvent, render, screen, within } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import type { DossierResponse } from '../../api/types'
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

/** Réponses communes de la vue détaillée : déclaration, pièces et historique (rechargé après chaque action). */
function routesDetail(d: DossierResponse, extra: Parameters<typeof mockApi>[0] = {}) {
  const historique = Array.from({ length: 4 }, () => ({ status: 200, body: [{ ancienStatut: null, nouveauStatut: 'OUVERT', acteur: 'systeme', survenueLe: '2026-12-01T10:00:01Z', libelle: 'Dossier ouvert' }] }))
  return mockApi({
    'GET /workflow/dossiers/5': [{ status: 200, body: d }],
    'GET /declarations/examen/7': [{ status: 200, body: examen }],
    'GET /document/examen/declarations/7/pieces': [
      { status: 200, body: [{ id: 'p1', nomFichier: 'titre.pdf', typeMime: 'application/pdf', taille: 2048, empreinteSha256: 'x', deposeeLe: '2026-11-30T09:00:00Z' }] },
    ],
    'GET /workflow/dossiers/5/historique': historique,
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
