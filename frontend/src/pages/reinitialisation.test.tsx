import { fireEvent, render, screen } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { describe, expect, it } from 'vitest'
import { AuthProvider } from '../auth/AuthContext'
import { mockApi } from '../test/helpers'
import Login from './Login'
import MotDePasseOublie from './MotDePasseOublie'
import Reinitialisation from './Reinitialisation'

const JETON = 'AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-abcde'

function afficher(entree: string) {
  const router = createMemoryRouter(
    [
      { path: '/mot-de-passe-oublie', element: <MotDePasseOublie /> },
      { path: '/reinitialisation', element: <Reinitialisation /> },
      { path: '/connexion', element: <Login /> },
    ],
    { initialEntries: [entree] },
  )
  render(
    <AuthProvider>
      <RouterProvider router={router} />
    </AuthProvider>,
  )
}

function saisir(libelle: string, valeur: string) {
  fireEvent.change(screen.getByLabelText(libelle), { target: { value: valeur } })
}

describe('Mot de passe oublié (S68)', () => {
  it('la demande affiche le même message, que le compte existe ou non', async () => {
    const appels = mockApi({ 'POST /auth/mot-de-passe/oubli': [{ status: 202 }] })
    afficher('/mot-de-passe-oublie')
    fireEvent.click(screen.getByRole('button', { name: 'Recevoir un lien' }))
    expect(screen.getByText('Saisissez une adresse e-mail valide.')).toBeDefined()
    saisir('Adresse e-mail', 'sara@test.ma')
    fireEvent.click(screen.getByRole('button', { name: 'Recevoir un lien' }))
    expect(await screen.findByText(/Si un compte actif correspond à cette adresse/)).toBeDefined()
    expect(appels[0].body).toEqual({ email: 'sara@test.ma' })
  })

  it('le lien permet de choisir un nouveau mot de passe, puis la connexion le confirme', async () => {
    const appels = mockApi({ 'POST /auth/mot-de-passe/reinitialisation': [{ status: 204 }] })
    afficher(`/reinitialisation?jeton=${JETON}`)
    saisir('Nouveau mot de passe', 'court')
    saisir('Confirmer le mot de passe', 'autre')
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer le mot de passe' }))
    expect(screen.getByText('Au moins 8 caractères.')).toBeDefined()
    saisir('Nouveau mot de passe', 'Nouveau2026!')
    saisir('Confirmer le mot de passe', 'Nouveau2026!')
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer le mot de passe' }))
    expect(await screen.findByText('Mot de passe modifié')).toBeDefined()
    expect(appels[0].body).toEqual({ jeton: JETON, nouveauMotDePasse: 'Nouveau2026!' })
  })

  it('lien expiré ou déjà utilisé : message du serveur et lien vers une nouvelle demande', async () => {
    mockApi({
      'POST /auth/mot-de-passe/reinitialisation': [
        { status: 400, body: { error: 'Lien de réinitialisation invalide ou expiré. Faites une nouvelle demande.' } },
      ],
    })
    afficher(`/reinitialisation?jeton=${JETON}`)
    saisir('Nouveau mot de passe', 'Nouveau2026!')
    saisir('Confirmer le mot de passe', 'Nouveau2026!')
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer le mot de passe' }))
    expect(await screen.findByText(/Lien de réinitialisation invalide ou expiré/)).toBeDefined()
    expect(screen.getByRole('link', { name: 'Nouvelle demande' })).toBeDefined()
  })

  it('lien incomplet : pas de formulaire', () => {
    mockApi({})
    afficher('/reinitialisation?jeton=abc')
    expect(screen.getByText('Lien incomplet')).toBeDefined()
    expect(screen.queryByLabelText('Nouveau mot de passe')).toBeNull()
  })

  it('la page de connexion propose « Mot de passe oublié ? »', () => {
    mockApi({})
    afficher('/connexion')
    expect(screen.getByRole('link', { name: 'Mot de passe oublié ?' }).getAttribute('href')).toBe('#/mot-de-passe-oublie')
  })
})
