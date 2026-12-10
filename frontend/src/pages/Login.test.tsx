import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { describe, expect, it } from 'vitest'
import { AuthProvider, useAuth } from '../auth/AuthContext'
import { accessToken, fakeJwt, mockApi } from '../test/helpers'
import Login from './Login'

function Accueil() {
  const { session } = useAuth()
  return <h1>Accueil {session?.email} {session?.role}</h1>
}

function afficherConnexion(state?: unknown) {
  const router = createMemoryRouter(
    [
      { path: '/', element: <Accueil /> },
      { path: '/connexion', element: <Login /> },
      { path: '/espace-declarant', element: <h1>Espace déclarant</h1> },
    ],
    { initialEntries: [{ pathname: '/connexion', state }] },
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

function seConnecter(email = 'juge@test.ma') {
  saisir('Adresse e-mail', email)
  saisir('Mot de passe', 'Password123')
  fireEvent.click(screen.getByRole('button', { name: 'Se connecter' }))
}

const intermediaire = (purpose: string) => fakeJwt({ sub: 'juge@test.ma', purpose })

describe('Connexion (S42, S86, S64)', () => {
  it("sans MFA : jeton d'accès puis accueil", async () => {
    const appels = mockApi({
      '/auth/login': [{ status: 200, body: { accessToken: accessToken('DECLARANT', 'sara@test.ma'), tokenType: 'Bearer', expiresIn: 900 } }],
    })
    afficherConnexion()
    seConnecter('sara@test.ma')
    expect(await screen.findByRole('heading', { name: /Accueil sara@test.ma DECLARANT/ })).toBeDefined()
    expect(appels[0].body).toEqual({ email: 'sara@test.ma', password: 'Password123' })
  })

  it('revient sur la page demandée avant la connexion', async () => {
    mockApi({ '/auth/login': [{ status: 200, body: { accessToken: accessToken('DECLARANT'), expiresIn: 900 } }] })
    afficherConnexion({ from: '/espace-declarant' })
    seConnecter()
    expect(await screen.findByRole('heading', { name: 'Espace déclarant' })).toBeDefined()
  })

  it('identifiants invalides : message clair, on reste sur le formulaire', async () => {
    mockApi({ '/auth/login': [{ status: 401, body: { error: 'Identifiants invalides' } }] })
    afficherConnexion()
    seConnecter()
    expect(await screen.findByText('Identifiants invalides')).toBeDefined()
    expect(screen.getByLabelText('Mot de passe')).toBeDefined()
  })

  it('champs vides : erreurs sous les champs, aucun appel', () => {
    const appels = mockApi({})
    afficherConnexion()
    fireEvent.click(screen.getByRole('button', { name: 'Se connecter' }))
    expect(screen.getByText('Saisissez votre adresse e-mail.')).toBeDefined()
    expect(screen.getByText('Saisissez votre mot de passe.')).toBeDefined()
    expect(appels).toHaveLength(0)
  })

  it("MFA actif : écran du code à 6 chiffres, code faux puis bon code (S86)", async () => {
    const appels = mockApi({
      '/auth/login': [{ status: 200, body: { mfaRequired: true, mfaToken: intermediaire('mfa'), expiresIn: 300 } }],
      '/auth/mfa/verify': [
        { status: 401, body: { error: 'Code MFA invalide' } },
        { status: 200, body: { accessToken: accessToken('MAGISTRAT', 'juge@test.ma'), expiresIn: 900 } },
      ],
    })
    afficherConnexion()
    seConnecter()
    await screen.findByLabelText('Code à 6 chiffres')

    saisir('Code à 6 chiffres', '12a')
    fireEvent.click(screen.getByRole('button', { name: 'Valider le code' }))
    expect(screen.getByText(/Saisissez les 6 chiffres/)).toBeDefined()

    saisir('Code à 6 chiffres', '111111')
    fireEvent.click(screen.getByRole('button', { name: 'Valider le code' }))
    expect(await screen.findByText(/Code incorrect/)).toBeDefined()

    saisir('Code à 6 chiffres', '222222')
    fireEvent.click(screen.getByRole('button', { name: 'Valider le code' }))
    expect(await screen.findByRole('heading', { name: /Accueil juge@test.ma MAGISTRAT/ })).toBeDefined()
    expect(appels.filter((a) => a.path === '/auth/mfa/verify').map((a) => a.body)).toEqual([
      { mfaToken: intermediaire('mfa'), code: '111111' },
      { mfaToken: intermediaire('mfa'), code: '222222' },
    ])
  })

  it('code saisi après expiration du jeton intermédiaire : retour au mot de passe avec un message clair', async () => {
    mockApi({
      '/auth/login': [{ status: 200, body: { mfaRequired: true, mfaToken: intermediaire('mfa'), expiresIn: 300 } }],
      '/auth/mfa/verify': [{ status: 401, body: { error: 'Identifiants invalides' } }],
    })
    afficherConnexion()
    seConnecter()
    saisir(await screen.findByLabelText('Code à 6 chiffres').then(() => 'Code à 6 chiffres'), '123456')
    fireEvent.click(screen.getByRole('button', { name: 'Valider le code' }))
    expect(await screen.findByText(/délai de saisie du code a expiré/)).toBeDefined()
    expect(screen.getByLabelText('Mot de passe')).toBeDefined()
  })

  it('trop de tentatives : le message du serveur est affiché', async () => {
    mockApi({
      '/auth/login': [{ status: 200, body: { mfaRequired: true, mfaToken: intermediaire('mfa'), expiresIn: 300 } }],
      '/auth/mfa/verify': [{ status: 429, body: { error: 'Trop de tentatives, réessayez plus tard' } }],
    })
    afficherConnexion()
    seConnecter()
    await screen.findByLabelText('Code à 6 chiffres')
    saisir('Code à 6 chiffres', '123456')
    fireEvent.click(screen.getByRole('button', { name: 'Valider le code' }))
    expect(await screen.findByText('Trop de tentatives, réessayez plus tard')).toBeDefined()
  })

  it('magistrat sans MFA : activation obligatoire (QR code, clé, premier code) puis accès (S64)', async () => {
    const appels = mockApi({
      '/auth/login': [{ status: 200, body: { mfaSetupRequired: true, mfaToken: intermediaire('mfa-enrolement'), expiresIn: 600 } }],
      '/auth/mfa/enrolement': [
        { status: 200, body: { secret: 'JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP', otpauthUri: 'otpauth://totp/DOP:juge@test.ma?secret=JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP&issuer=DOP' } },
      ],
      '/auth/mfa/enrolement/activation': [
        { status: 200, body: { accessToken: accessToken('MAGISTRAT', 'juge@test.ma'), expiresIn: 900 } },
      ],
    })
    afficherConnexion()
    seConnecter()
    expect(await screen.findByRole('img', { name: /QR code/ })).toBeDefined()
    expect(screen.getByText('JBSW Y3DP EHPK 3PXP JBSW Y3DP EHPK 3PXP')).toBeDefined()
    expect(screen.getByText(/obligatoire/)).toBeDefined()

    saisir('Code à 6 chiffres', '654321')
    fireEvent.click(screen.getByRole('button', { name: 'Activer et me connecter' }))
    expect(await screen.findByRole('heading', { name: /Accueil juge@test.ma MAGISTRAT/ })).toBeDefined()
    await waitFor(() =>
      expect(appels.map((a) => a.path)).toEqual(['/auth/login', '/auth/mfa/enrolement', '/auth/mfa/enrolement/activation']),
    )
  })

  it("après l'inscription : message de succès et e-mail prérempli", () => {
    mockApi({})
    afficherConnexion({ inscrit: 'nouveau@test.ma' })
    expect(screen.getByText('Compte créé')).toBeDefined()
    expect((screen.getByLabelText('Adresse e-mail') as HTMLInputElement).value).toBe('nouveau@test.ma')
  })

  it('compte créé par un administrateur : mot de passe définitif, puis enrôlement MFA (S48)', async () => {
    const appels = mockApi({
      '/auth/login': [{ status: 200, body: { passwordChangeRequired: true, mfaToken: intermediaire('mot-de-passe'), expiresIn: 600 } }],
      '/auth/mot-de-passe/initial': [
        { status: 400, body: { error: 'Le nouveau mot de passe doit être différent du mot de passe provisoire' } },
        { status: 200, body: { mfaSetupRequired: true, mfaToken: intermediaire('mfa-enrolement'), expiresIn: 600 } },
      ],
      '/auth/mfa/enrolement': [{ status: 200, body: { secret: 'JBSWY3DPEHPK3PXP', otpauthUri: 'otpauth://totp/DOP:juge@test.ma?secret=JBSWY3DPEHPK3PXP' } }],
    })
    afficherConnexion()
    seConnecter()
    expect(await screen.findByRole('heading', { name: 'Choisir votre mot de passe' })).toBeDefined()

    saisir('Nouveau mot de passe', 'court')
    saisir('Confirmer le mot de passe', 'autre')
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer et continuer' }))
    expect(screen.getByText('Au moins 8 caractères.')).toBeDefined()
    expect(screen.getByText('Les deux mots de passe ne sont pas identiques.')).toBeDefined()

    saisir('Nouveau mot de passe', 'Password123')
    saisir('Confirmer le mot de passe', 'Password123')
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer et continuer' }))
    expect(await screen.findByText('Le nouveau mot de passe doit être différent du mot de passe provisoire')).toBeDefined()

    saisir('Nouveau mot de passe', 'MonSecret2026')
    saisir('Confirmer le mot de passe', 'MonSecret2026')
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer et continuer' }))
    await waitFor(() => expect(appels.some((a) => a.path === '/auth/mfa/enrolement')).toBe(true))
    const choix = appels.filter((a) => a.path === '/auth/mot-de-passe/initial')
    expect(choix[1].body).toEqual({ mfaToken: intermediaire('mot-de-passe'), nouveauMotDePasse: 'MonSecret2026' })
  })

  it('mot de passe provisoire : jeton intermédiaire expiré, retour au formulaire de connexion', async () => {
    mockApi({
      '/auth/login': [{ status: 200, body: { passwordChangeRequired: true, mfaToken: intermediaire('mot-de-passe'), expiresIn: 600 } }],
      '/auth/mot-de-passe/initial': [{ status: 401, body: { error: 'Jeton expiré' } }],
    })
    afficherConnexion()
    seConnecter()
    await screen.findByLabelText('Nouveau mot de passe')
    saisir('Nouveau mot de passe', 'MonSecret2026')
    saisir('Confirmer le mot de passe', 'MonSecret2026')
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer et continuer' }))
    expect(await screen.findByText(/Le délai pour choisir votre mot de passe a expiré/)).toBeDefined()
    expect(screen.getByLabelText('Mot de passe')).toBeDefined()
  })
})
