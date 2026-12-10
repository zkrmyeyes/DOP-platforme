import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { brouillon } from '../../test/declarations'
import { mockApi } from '../../test/helpers'
import FormulaireDeclaration from './FormulaireDeclaration'

function afficher() {
  return render(
    <MemoryRouter initialEntries={['/declarations/7']}>
      <Routes>
        <Route path="/declarations/:id" element={<FormulaireDeclaration />} />
      </Routes>
    </MemoryRouter>,
  )
}

const titre = (n: number, libelle: string) => screen.findByRole('heading', { name: `Étape ${n} sur 7 : ${libelle}` })

describe('Formulaire de déclaration en étapes', () => {
  it('bloque l’étape suivante sans année de référence, puis enregistre le brouillon avant d’avancer', async () => {
    vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
    const appels = mockApi({
      'GET /declarations/7': [{ status: 200, body: brouillon() }],
      'PATCH /declarations/7/brouillon': [{ status: 200, body: brouillon({ anneeReference: 2026, version: 1 }) }],
      'GET /declarations/7/biens-immobiliers': [{ status: 200, body: [] }],
    })
    afficher()
    await titre(1, 'Informations générales')

    fireEvent.click(screen.getByRole('button', { name: 'Étape suivante' }))
    expect(await screen.findByText("L'année de référence est obligatoire.")).toBeDefined()
    expect(appels.some((a) => a.method === 'PATCH')).toBe(false)

    fireEvent.change(screen.getByLabelText(/Année de référence/), { target: { value: '2026' } })
    fireEvent.click(screen.getByRole('button', { name: 'Étape suivante' }))
    await titre(2, 'Biens immobiliers')
    expect(appels.find((a) => a.method === 'PATCH')?.body).toMatchObject({ anneeReference: 2026, version: 0 })
    expect(screen.getByRole('button', { name: /Biens immobiliers/ }).getAttribute('aria-current')).toBe('step')
  })

  it('refuse de changer d’étape quand un élément est en cours de saisie', async () => {
    vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
    mockApi({
      'GET /declarations/7': [{ status: 200, body: brouillon({ anneeReference: 2026 }) }],
      'GET /declarations/7/biens-immobiliers': [{ status: 200, body: [] }],
    })
    afficher()
    await titre(1, 'Informations générales')
    fireEvent.click(screen.getByRole('button', { name: 'Étape suivante' }))
    await titre(2, 'Biens immobiliers')

    fireEvent.click(await screen.findByRole('button', { name: 'Ajouter un bien immobilier' }))
    fireEvent.change(screen.getByLabelText('Adresse du bien'), { target: { value: 'Rabat' } })
    fireEvent.click(screen.getByRole('button', { name: 'Étape suivante' }))
    expect(await screen.findByText(/Enregistrez ou annulez l'élément en cours de saisie/)).toBeDefined()
    expect(screen.getByRole('heading', { name: /Étape 2 sur 7/ })).toBeDefined()
  })

  it('exige l’attestation et une confirmation, soumet avec la dernière version puis propose le récépissé', async () => {
    vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
    const soumise = brouillon({
      anneeReference: 2026,
      statut: 'SOUMISE',
      version: 4,
      numeroDepot: 'DOP-2026-000123',
      soumiseLe: '2026-12-10T10:15:00Z',
    })
    const pdf = new Blob(['%PDF-1.7'], { type: 'application/pdf' })
    const appels = mockApi({
      'GET /declarations/7': [
        { status: 200, body: brouillon({ anneeReference: 2026, version: 2 }) },
        { status: 200, body: brouillon({ anneeReference: 2026, version: 3 }) },
      ],
      'POST /declarations/7/soumission': [{ status: 200, body: soumise }],
      '/document/declarations/7/recepisse': [
        { status: 200, body: pdf, headers: { 'Content-Disposition': 'attachment; filename="recepisse-DOP-2026-000123.pdf"' } },
      ],
    })
    const createObjectURL = vi.fn(() => 'blob:recepisse')
    vi.stubGlobal('URL', Object.assign(URL, { createObjectURL, revokeObjectURL: vi.fn() }))
    const clics: string[] = []
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      clics.push(this.download)
    })

    afficher()
    await titre(1, 'Informations générales')
    fireEvent.click(screen.getByRole('button', { name: /Vérification et soumission/ }))
    await titre(7, 'Vérification et soumission')

    fireEvent.click(screen.getByRole('button', { name: 'Soumettre ma déclaration' }))
    expect(await screen.findByText("Cochez l'attestation sur l'honneur pour soumettre.")).toBeDefined()

    fireEvent.click(screen.getByLabelText(/J'atteste sur l'honneur/))
    fireEvent.click(screen.getByRole('button', { name: 'Soumettre ma déclaration' }))
    expect(appels.some((a) => a.path.endsWith('/soumission'))).toBe(false)
    fireEvent.click(screen.getByRole('button', { name: 'Oui, soumettre' }))

    expect(await screen.findByText('DOP-2026-000123')).toBeDefined()
    const soumission = appels.find((a) => a.path.endsWith('/soumission'))
    expect(soumission?.body).toEqual({ attestationSurLHonneur: true, version: 3 })

    fireEvent.click(screen.getByRole('button', { name: 'Télécharger le récépissé (PDF signé)' }))
    await vi.waitFor(() => expect(clics).toEqual(['recepisse-DOP-2026-000123.pdf']))
  })
})
