import { fireEvent, render, screen, within } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import type { AssujettiResponse, ImportResultResponse } from '../../api/types'
import { mockApi } from '../../test/helpers'
import Assujettis from '../Assujettis'

function assujetti(surcharges: Partial<AssujettiResponse>): AssujettiResponse {
  return {
    id: 1, cin: 'AB123456', nom: 'Alaoui', prenom: 'Sara', email: 'sara@test.ma', fonction: 'Chef', organisme: 'Ministère X',
    dateEntreeFonction: '2026-09-01', categorie: 'FONCTIONNAIRE_ETAT', libelleCategorie: 'Fonctionnaire de l’État', ressort: 'CRC_RABAT',
    echeanceDeclaration: '2026-12-01', echeanceRenouvellement: '2029-12-01', statutEcheance: 'DEPASSEE', joursRestants: -9,
    importId: 1, statutListe: 'VALIDEE', importedAt: '2026-09-02T10:00:00Z', importedBy: 'tutelle@test.ma',
    categorieModifieeLe: null, categorieModifieePar: null,
    conformite: 'EN_RETARD', libelleConformite: 'Non déposée, délai dépassé', dernierDepotLe: null, dernierNumeroDepot: null,
    ...surcharges,
  }
}

const liste: ImportResultResponse = {
  importId: 3, source: 'CSV:liste.csv', importedAt: '2026-12-09T10:00:00Z', importedBy: 'tutelle@test.ma',
  totalLignes: 2, crees: 2, misAJour: 0, statut: 'BROUILLON', valideeLe: null, valideePar: null,
}

const sara = assujetti({ conformite: 'DEPOSEE', dernierNumeroDepot: 'DOP-2026-000007', dernierDepotLe: '2026-11-20T10:00:00Z', statutEcheance: 'A_VENIR' })
const omar = assujetti({ id: 2, cin: 'CD654321', nom: 'Benani', prenom: 'Omar' })

function routes(extra: Parameters<typeof mockApi>[0] = {}) {
  const fois = <T,>(body: T) => Array.from({ length: 3 }, () => ({ status: 200, body }))
  return mockApi({
    'GET /assujettis': fois([sara, omar]),
    'GET /assujettis/conformite': fois({ total: 2, deposees: 1, enAttente: 0, enRetard: 1, tauxDepot: 50 }),
    'GET /assujettis/imports': fois([liste]),
    ...extra,
  })
}

describe('Espace autorité de tutelle', () => {
  it('affiche l’indicateur de conformité et la situation de chaque assujetti', async () => {
    routes()
    render(<Assujettis />)
    expect(await screen.findByText('50 %')).toBeDefined()
    expect(screen.getByText('Taux de dépôt (1 sur 2)')).toBeDefined()
    const tableau = (await screen.findByText('Benani Omar')).closest('table') as HTMLElement
    expect(within(tableau).getByText('n° DOP-2026-000007, le 20/11/2026')).toBeDefined()

    fireEvent.change(screen.getByLabelText('Situation'), { target: { value: 'EN_RETARD' } })
    expect(within(tableau).queryByText('Alaoui Sara')).toBeNull()
    expect(within(tableau).getByText('Benani Omar')).toBeDefined()
  })

  it('un fichier refusé affiche chaque erreur avec sa ligne de tableur et sa colonne', async () => {
    routes({
      'POST /assujettis/import': [
        {
          status: 422,
          body: {
            error: 'Import CSV refusé',
            details: [
              { ligne: 1, champ: 'email', message: 'adresse e-mail invalide' },
              { ligne: 3, champ: 'dateEntreeFonction', message: 'date invalide' },
            ],
          },
        },
      ],
    })
    render(<Assujettis />)
    await screen.findByText('50 %')
    fireEvent.click(screen.getByRole('button', { name: 'Importer' }))
    expect(await screen.findByText('Choisissez un fichier CSV.')).toBeDefined()

    const fichier = new File(['cin;nom\n'], 'liste.csv', { type: 'text/csv' })
    fireEvent.change(screen.getByLabelText('Fichier CSV'), { target: { files: [fichier] } })
    fireEvent.click(screen.getByRole('button', { name: 'Importer' }))
    expect(await screen.findByText('Fichier refusé, aucune ligne importée')).toBeDefined()
    const erreurs = screen.getByRole('table', { name: 'Erreurs du fichier' })
    const lignes = within(erreurs).getAllByRole('row').slice(1).map((r) => r.textContent)
    expect(lignes).toEqual(['2emailadresse e-mail invalide', '4date_entree_fonctiondate invalide'])
  })

  it('refuse un fichier qui n’est pas un CSV sans l’envoyer', async () => {
    const appels = routes()
    render(<Assujettis />)
    await screen.findByText('50 %')
    fireEvent.change(screen.getByLabelText('Fichier CSV'), { target: { files: [new File(['x'], 'liste.xlsx')] } })
    fireEvent.click(screen.getByRole('button', { name: 'Importer' }))
    expect(await screen.findByText('Le fichier doit être au format CSV (.csv).')).toBeDefined()
    expect(appels.some((a) => a.method === 'POST')).toBe(false)
  })

  it('un import réussi recharge les listes ; la validation demande une confirmation', async () => {
    const appels = routes({
      'POST /assujettis/import': [{ status: 201, body: liste }],
      'POST /assujettis/imports/3/validation': [{ status: 200, body: { ...liste, statut: 'VALIDEE' } }],
    })
    render(<Assujettis />)
    await screen.findByText('50 %')
    fireEvent.change(screen.getByLabelText('Fichier CSV'), { target: { files: [new File(['cin;nom\n'], 'liste.csv')] } })
    fireEvent.click(screen.getByRole('button', { name: 'Importer' }))
    expect(await screen.findByText(/2 assujetti\(s\) ajouté\(s\)/)).toBeDefined()
    expect(appels.find((a) => a.method === 'POST')?.body).toBeInstanceOf(FormData)

    fireEvent.click(await screen.findByRole('button', { name: 'Valider' }))
    expect(appels.some((a) => a.path.endsWith('/validation'))).toBe(false)
    fireEvent.click(screen.getByRole('button', { name: 'Confirmer la validation' }))
    await vi.waitFor(() => expect(appels.some((a) => a.path.endsWith('/validation'))).toBe(true))
    await vi.waitFor(() => expect(appels.filter((a) => a.path === '/assujettis/imports').length).toBe(3))
  })
})
