import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it } from 'vitest'
import { brouillon } from '../test/declarations'
import { mockApi } from '../test/helpers'
import MesDeclarations from './MesDeclarations'

function afficher() {
  return render(
    <MemoryRouter initialEntries={['/declarations']}>
      <Routes>
        <Route path="/declarations" element={<MesDeclarations />} />
        <Route path="/declarations/:id" element={<p>Formulaire ouvert</p>} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('Mes déclarations', () => {
  it('liste les brouillons à reprendre et les déclarations déposées', async () => {
    mockApi({
      'GET /declarations': [
        {
          status: 200,
          body: [
            brouillon({ id: 1, anneeReference: 2026 }),
            brouillon({ id: 2, statut: 'SOUMISE', anneeReference: 2023, numeroDepot: 'DOP-2023-000042', soumiseLe: '2024-02-01T10:00:00Z' }),
          ],
        },
      ],
    })
    afficher()
    expect((await screen.findByRole('link', { name: 'Reprendre' })).getAttribute('href')).toBe('#/declarations/1')
    expect(screen.getByRole('link', { name: 'Consulter' }).getAttribute('href')).toBe('#/declarations/2')
    expect(screen.getByText('n° DOP-2023-000042')).toBeDefined()
    expect(screen.getByText('Déposée le 01/02/2024')).toBeDefined()
  })

  it('une cessation exige sa date, puis la création ouvre le formulaire', async () => {
    const appels = mockApi({
      'GET /declarations': [{ status: 200, body: [] }],
      'POST /declarations': [{ status: 201, body: brouillon({ id: 9, type: 'CESSATION', dateCessation: '2026-11-30' }) }],
    })
    afficher()
    await screen.findByText("Vous n'avez encore aucune déclaration.")
    fireEvent.change(screen.getByLabelText('Type de déclaration'), { target: { value: 'CESSATION' } })
    fireEvent.click(screen.getByRole('button', { name: 'Commencer la déclaration' }))
    expect(await screen.findByText('La date de cessation de fonctions est obligatoire.')).toBeDefined()
    expect(appels.some((a) => a.method === 'POST')).toBe(false)

    fireEvent.change(screen.getByLabelText('Date de cessation de fonctions'), { target: { value: '2026-11-30' } })
    fireEvent.click(screen.getByRole('button', { name: 'Commencer la déclaration' }))
    expect(await screen.findByText('Formulaire ouvert')).toBeDefined()
    expect(appels.find((a) => a.method === 'POST')?.body).toEqual({ type: 'CESSATION', dateCessation: '2026-11-30' })
  })

  it('affiche le refus du serveur (liste d’assujettis non validée, par exemple)', async () => {
    mockApi({
      'GET /declarations': [{ status: 200, body: [] }],
      'POST /declarations': [{ status: 403, body: { error: "La liste des assujettis n'est pas encore validée" } }],
    })
    afficher()
    await screen.findByText("Vous n'avez encore aucune déclaration.")
    fireEvent.click(screen.getByRole('button', { name: 'Commencer la déclaration' }))
    expect(await screen.findByText("La liste des assujettis n'est pas encore validée")).toBeDefined()
  })
})
