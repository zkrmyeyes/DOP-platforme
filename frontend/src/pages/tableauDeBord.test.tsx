import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { LigneTableauDeBord, TableauDeBordResponse } from '../api/types'
import { mockApi } from '../test/helpers'
import TableauDeBord from './TableauDeBord'

function ligne(l: Partial<LigneTableauDeBord>): LigneTableauDeBord {
  return {
    categorie: 'FONCTIONNAIRE_ETAT', libelle: 'Fonctionnaire ou agent de l’État', assujettis: 2, deposees: 1, enAttente: 0,
    defaillants: 1, tauxDepot: 50, declarations: 2, misesEnDemeure: 1, ...l,
  }
}

const tableau: TableauDeBordResponse = {
  ressort: null,
  libelleRessort: null,
  global: ligne({ categorie: null, libelle: 'Ensemble', assujettis: 4, deposees: 1, enAttente: 1, defaillants: 2, tauxDepot: 25, declarations: 2, misesEnDemeure: 2 }),
  parCategorie: [
    ligne({}),
    ligne({ categorie: 'ELU_COLLECTIVITE_TERRITORIALE', libelle: 'Élu d’un conseil de collectivité territoriale', deposees: 0, enAttente: 1, tauxDepot: 0, declarations: 0 }),
    ligne({ categorie: 'AGENT_ETABLISSEMENT_PUBLIC', libelle: 'Agent d’un établissement public', assujettis: 0, deposees: 0, defaillants: 0, tauxDepot: 100, declarations: 0, misesEnDemeure: 0 }),
  ],
}

describe('Tableau de bord de conformité (S74)', () => {
  it('affiche les chiffres clés, une jauge par catégorie et le détail en tableau', async () => {
    mockApi({ '/assujettis/tableau-de-bord': [{ status: 200, body: tableau }] })
    render(<TableauDeBord />)
    expect(await screen.findByText('25 %', { selector: '.ds-stat__value bdi' })).toBeDefined()
    expect(screen.getByText('Taux de dépôt (1 assujetti(s) sur 4 en règle)')).toBeDefined()
    expect(screen.getByText('Défaillants (échéance dépassée sans dépôt)').previousSibling?.textContent).toBe('2')

    const jauges = screen.getAllByRole('meter')
    expect(jauges).toHaveLength(2)                                   // la catégorie vide n'a pas de barre
    expect(jauges[0].getAttribute('aria-valuenow')).toBe('50')
    expect(jauges[0].getAttribute('aria-valuetext')).toBe('Fonctionnaire ou agent de l’État : 50 % (1 sur 2), 1 défaillant(s)')
    expect(screen.getByText('Aucun assujetti')).toBeDefined()

    const total = screen.getByRole('rowheader', { name: 'Ensemble' }).closest('tr') as HTMLElement
    expect(within(total).getAllByRole('cell').map((c) => c.textContent)).toEqual(['4', '1', '1', '2', '25 %', '2', '2'])
    const vide = screen.getByRole('rowheader', { name: 'Agent d’un établissement public' }).closest('tr') as HTMLElement
    expect(within(vide).getAllByRole('cell')[4].textContent).toBe('—')
  })

  it('un magistrat voit le nom de son ressort', async () => {
    mockApi({
      '/assujettis/tableau-de-bord': [
        { status: 200, body: { ...tableau, ressort: 'CRC_FES', libelleRessort: 'Cour régionale des comptes de Fès' } },
      ],
    })
    render(<TableauDeBord />)
    expect(await screen.findByText('Cour régionale des comptes de Fès')).toBeDefined()
  })
})
