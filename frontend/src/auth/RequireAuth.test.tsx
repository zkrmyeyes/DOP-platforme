import { act, fireEvent, render, screen } from '@testing-library/react'
import { useLayoutEffect } from 'react'
import { createMemoryRouter, Outlet, RouterProvider } from 'react-router'
import { describe, expect, it } from 'vitest'
import type { Role } from '../api/types'
import Login from '../pages/Login'
import { accessToken, mockApi } from '../test/helpers'
import { AuthProvider, useAuth } from './AuthContext'
import { liensNavigation } from './navigation'
import { RequireAuth } from './RequireAuth'

let auth: ReturnType<typeof useAuth>
function Sonde() {
  const valeur = useAuth()
  // pendant le commit : la valeur lue par le test est celle de l'écran affiché
  useLayoutEffect(() => {
    auth = valeur
  })
  return null
}

const routes = [
  { path: '/', element: <h1>Accueil public</h1> },
  { path: '/connexion', element: <Login /> },
  {
    element: (
      <RequireAuth roles={['DECLARANT']}>
        <Outlet />
      </RequireAuth>
    ),
    children: [{ path: '/espace-declarant', element: <h1>Mon espace déclarant</h1> }],
  },
  {
    element: (
      <RequireAuth roles={['AUTORITE_TUTELLE']}>
        <Outlet />
      </RequireAuth>
    ),
    children: [{ path: '/assujettis', element: <h1>Liste des assujettis</h1> }],
  },
]

/** Ouvre l'application sur `adresse`, connecté avec `role` (ou anonyme). */
function ouvrir(adresse: string, role?: Role) {
  const { rerender } = render(
    <AuthProvider>
      <Sonde />
    </AuthProvider>,
  )
  if (role) act(() => void auth.signIn(accessToken(role), 900))
  const router = createMemoryRouter(routes, { initialEntries: [adresse] })
  rerender(
    <AuthProvider>
      <Sonde />
      <RouterProvider router={router} />
    </AuthProvider>,
  )
  return router
}

describe('Routes protégées (S43)', () => {
  it('sans session : redirection vers la connexion, puis retour à la page demandée', async () => {
    mockApi({ '/auth/login': [{ status: 200, body: { accessToken: accessToken('DECLARANT'), expiresIn: 900 } }] })
    const router = ouvrir('/espace-declarant')
    expect(router.state.location.pathname).toBe('/connexion')
    fireEvent.change(screen.getByLabelText('Adresse e-mail'), { target: { value: 'sara@test.ma' } })
    fireEvent.change(screen.getByLabelText('Mot de passe'), { target: { value: 'Password123' } })
    fireEvent.click(screen.getByRole('button', { name: 'Se connecter' }))
    expect(await screen.findByRole('heading', { name: 'Mon espace déclarant' })).toBeDefined()
  })

  it('avec le bon rôle : la page s’affiche', () => {
    ouvrir('/assujettis', 'AUTORITE_TUTELLE')
    expect(screen.getByRole('heading', { name: 'Liste des assujettis' })).toBeDefined()
  })

  it('avec un autre rôle : écran « accès refusé », sans le contenu', () => {
    ouvrir('/assujettis', 'DECLARANT')
    expect(screen.getByRole('heading', { name: 'Accès refusé' })).toBeDefined()
    expect(screen.queryByText('Liste des assujettis')).toBeNull()
    expect(screen.getByRole('link', { name: 'Retour à mon espace' }).getAttribute('href')).toBe('#/espace-declarant')
  })

  it('après expiration de la session, la page protégée renvoie vers la connexion', () => {
    const router = ouvrir('/espace-declarant', 'DECLARANT')
    expect(screen.getByRole('heading', { name: 'Mon espace déclarant' })).toBeDefined()
    act(() => auth.signOut('expired'))
    expect(router.state.location.pathname).toBe('/connexion')
  })
})

describe('Menus selon le rôle (S43)', () => {
  const t = (cle: string) => cle
  const session = (role: Role) => ({ email: 'x@test.ma', role, ressort: null, expiresAt: Date.now() + 1000 })
  const hrefs = (role?: Role) => liensNavigation(role ? session(role) : null, t).map((l) => l.href)

  it('chaque rôle ne voit que ses espaces', () => {
    expect(hrefs()).toEqual(['#/', '#/connexion'])
    expect(hrefs('DECLARANT')).toEqual(['#/', '#/espace-declarant', '#/declarations'])
    expect(hrefs('AUTORITE_TUTELLE')).toEqual(['#/', '#/assujettis', '#/tableau-de-bord'])
    expect(hrefs('MAGISTRAT')).not.toContain('#/assujettis')
    expect(hrefs('MAGISTRAT')).toContain('#/dossiers')
    expect(hrefs('MAGISTRAT')).toContain('#/tableau-de-bord')
    expect(hrefs('ADMIN')).toEqual(['#/', '#/comptes', '#/journal-audit'])
  })
})
