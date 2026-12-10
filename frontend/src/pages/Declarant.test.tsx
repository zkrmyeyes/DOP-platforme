import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { mockApi } from '../test/helpers'
import Declarant from './Declarant'

describe('Espace déclarant', () => {
  it('affiche la situation et les échéances renvoyées par l’API', async () => {
    mockApi({
      '/assujettis/me/verification': [
        {
          status: 200,
          body: {
            assujetti: true,
            accesFormulaire: true,
            depotAutorise: true,
            message: 'Vous figurez sur la liste des assujettis : vous devez déposer une déclaration.',
            echeanceDeclaration: '2027-03-31',
            echeanceRenouvellement: '2030-03-31',
            statutEcheance: 'PROCHE',
          },
        },
      ],
    })
    render(<Declarant />)
    expect(await screen.findByText(/vous devez déposer une déclaration/)).toBeDefined()
    expect(screen.getByText('31/03/2027')).toBeDefined()
    expect(screen.getByText('Échéance proche')).toBeDefined()
    expect(screen.getByText('31/03/2030')).toBeDefined()
  })

  it('en cas d’erreur, un message et un bouton « Réessayer »', async () => {
    mockApi({
      '/assujettis/me/verification': [
        { status: 503, body: null },
        { status: 200, body: { assujetti: false, accesFormulaire: false, depotAutorise: false } },
      ],
    })
    render(<Declarant />)
    expect(await screen.findByText('Chargement impossible')).toBeDefined()
    fireEvent.click(screen.getByRole('button', { name: 'Réessayer' }))
    expect(await screen.findByText('Vous ne figurez sur aucune liste d’assujettis.')).toBeDefined()
  })
})
