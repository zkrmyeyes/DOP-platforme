import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { describe, expect, it } from 'vitest'
import type { NotificationResponse } from '../../api/types'
import { ClocheNotifications, NOTIFICATIONS_MAJ } from '../../components/ClocheNotifications'
import { mockApi } from '../../test/helpers'
import Notifications from './Notifications'

const depot: NotificationResponse = {
  id: 1, type: 'DEPOT_CONFIRME', titre: 'Déclaration déposée', lien: '/declarations/43', creeLe: '2026-12-10T10:00:00Z', lue: true,
  message: 'Votre déclaration n° DOP-2026-000043 a bien été déposée le 10/12/2026 à 10:59.',
}
const observation: NotificationResponse = {
  id: 2, type: 'OBSERVATION', titre: 'Observation sur votre déclaration', lien: '/espace-declarant', creeLe: '2026-12-11T10:00:00Z', lue: false,
  message: 'Vous disposez de 60 jours pour y répondre, jusqu’au 09/02/2027.',
}
const miseEnDemeure: NotificationResponse = {
  id: 3, type: 'MISE_EN_DEMEURE', titre: 'Mise en demeure', lien: '/espace-declarant', creeLe: '2027-02-10T10:00:00Z', lue: false,
  message: 'Vous êtes mis en demeure de régulariser dans un délai de 60 jours.',
}

const rappel: NotificationResponse = {
  id: 4, type: 'RAPPEL_ECHEANCE', titre: 'Rappel : déclaration de cessation à déposer', lien: '/declarations/57',
  creeLe: '2026-12-10T08:00:00Z', lue: false,
  message: 'Votre déclaration de cessation de fonctions doit être déposée au plus tard le 20/12/2026 (dans 10 jours).',
}

function afficher() {
  const router = createMemoryRouter(
    [
      { path: '/notifications', element: <Notifications /> },
      { path: '/espace-declarant', element: <h1>Espace déclarant</h1> },
      { path: '/declarations/:id', element: <h1>Brouillon de déclaration</h1> },
    ],
    { initialEntries: ['/notifications'] },
  )
  render(<RouterProvider router={router} />)
}

describe('Centre de notifications (S49)', () => {
  it('liste les notifications, signale les nouvelles et les marque comme lues', async () => {
    const appels = mockApi({
      'GET /notification/mes-notifications?limite=50': [
        { status: 200, body: [miseEnDemeure, observation, depot] },
        { status: 200, body: [miseEnDemeure, { ...observation, lue: true }, depot] },
        { status: 200, body: [{ ...miseEnDemeure, lue: true }, { ...observation, lue: true }, depot] },
      ],
      'POST /notification/mes-notifications/2/lue': [{ status: 204 }],
      'POST /notification/mes-notifications/lues': [{ status: 204 }],
    })
    afficher()
    expect(await screen.findByText('2 notification(s) non lue(s).')).toBeDefined()
    expect(screen.getAllByText('Nouveau')).toHaveLength(2)
    expect(screen.getByText(/délai de 60 jours/)).toBeDefined()

    fireEvent.click(screen.getByRole('button', { name: 'Marquer comme lue : Observation sur votre déclaration' }))
    expect(await screen.findByText('1 notification(s) non lue(s).')).toBeDefined()
    fireEvent.click(screen.getByRole('button', { name: 'Tout marquer comme lu' }))
    expect(await screen.findByText('Tout est lu.')).toBeDefined()
    expect(appels.filter((a) => a.method === 'POST').map((a) => a.path)).toEqual([
      '/notification/mes-notifications/2/lue',
      '/notification/mes-notifications/lues',
    ])
  })

  it('« Voir le détail » marque la notification comme lue puis ouvre la page concernée', async () => {
    const appels = mockApi({
      'GET /notification/mes-notifications?limite=50': [
        { status: 200, body: [observation] },
        { status: 200, body: [{ ...observation, lue: true }] },
      ],
      'POST /notification/mes-notifications/2/lue': [{ status: 204 }],
    })
    afficher()
    fireEvent.click(await screen.findByRole('button', { name: 'Voir le détail : Observation sur votre déclaration' }))
    expect(await screen.findByRole('heading', { name: 'Espace déclarant' })).toBeDefined()
    expect(appels.some((a) => a.method === 'POST')).toBe(true)
  })

  it('un rappel d’échéance (S37) est signalé en avertissement et mène au brouillon concerné', async () => {
    mockApi({
      'GET /notification/mes-notifications?limite=50': [
        { status: 200, body: [rappel, depot] },
        { status: 200, body: [{ ...rappel, lue: true }, depot] },
      ],
      'POST /notification/mes-notifications/4/lue': [{ status: 204 }],
    })
    afficher()
    const titre = await screen.findByText('Rappel : déclaration de cessation à déposer')
    expect(titre.className).toContain('ds-badge--warning')
    expect(screen.getByText(/au plus tard le 20\/12\/2026 \(dans 10 jours\)/)).toBeDefined()
    fireEvent.click(screen.getByRole('button', { name: 'Voir le détail : Rappel : déclaration de cessation à déposer' }))
    expect(await screen.findByRole('heading', { name: 'Brouillon de déclaration' })).toBeDefined()
  })

  it('aucune notification : message clair', async () => {
    mockApi({ 'GET /notification/mes-notifications?limite=50': [{ status: 200, body: [] }] })
    afficher()
    expect(await screen.findByText("Vous n'avez aucune notification.")).toBeDefined()
  })

  it('la cloche affiche le nombre de non lues et se met à jour après une lecture', async () => {
    mockApi({
      'GET /notification/mes-notifications/non-lues': [
        { status: 200, body: { nombre: 3 } },
        { status: 200, body: { nombre: 0 } },
      ],
    })
    render(<ClocheNotifications page="/" libelle="Notifications" nonLuesLibelle="non lue(s)" />)
    expect(await screen.findByRole('link', { name: 'Notifications, 3 non lue(s)' })).toBeDefined()
    expect(screen.getByText('3')).toBeDefined()
    act(() => {
      window.dispatchEvent(new Event(NOTIFICATIONS_MAJ))
    })
    await waitFor(() => expect(screen.getByRole('link', { name: 'Notifications' })).toBeDefined())
    expect(screen.queryByText('3')).toBeNull()
  })
})
