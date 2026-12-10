import { act, render, screen } from '@testing-library/react'
import { useLayoutEffect } from 'react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { request } from '../api/client'
import { accessToken, mockApi } from '../test/helpers'
import { AuthProvider, useAuth } from './AuthContext'

let auth: ReturnType<typeof useAuth>
function Sonde() {
  const valeur = useAuth()
  // pendant le commit : la valeur lue par le test est celle de l'écran affiché
  useLayoutEffect(() => {
    auth = valeur
  })
  return <p>{valeur.session ? `connecté : ${valeur.session.email} (${valeur.session.role})` : 'anonyme'}</p>
}

describe('AuthProvider', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    render(
      <AuthProvider>
        <Sonde />
      </AuthProvider>,
    )
  })
  afterEach(() => vi.useRealTimers())

  it("garde le jeton en mémoire seulement : rien dans le stockage du navigateur ni dans les cookies", () => {
    act(() => {
      auth.signIn(accessToken('DECLARANT', 'sara@test.ma'), 900)
    })
    expect(screen.getByText('connecté : sara@test.ma (DECLARANT)')).toBeDefined()
    expect(localStorage.length).toBe(0)
    expect(sessionStorage.length).toBe(0)
    expect(document.cookie).toBe('')
  })

  it("déconnecte automatiquement à l'expiration (15 min) et prévient l'utilisateur", () => {
    act(() => {
      auth.signIn(accessToken('DECLARANT'), 900)
    })
    act(() => {
      vi.advanceTimersByTime(899_000)
    })
    expect(auth.session).not.toBeNull()
    act(() => {
      vi.advanceTimersByTime(1_000)
    })
    expect(screen.getByText('anonyme')).toBeDefined()
    expect(auth.notice).toMatch(/session a expiré/)
  })

  it("ajoute le jeton aux appels de l'API, et un 401 vaut session expirée", async () => {
    const jeton = accessToken('DECLARANT')
    act(() => {
      auth.signIn(jeton, 900)
    })
    mockApi({ '/declarations': [{ status: 401, body: null }] })
    await act(async () => {
      await expect(request('/declarations')).rejects.toThrow(/session a expiré/)
    })
    const fetchMock = vi.mocked(fetch)
    const headers = fetchMock.mock.calls[0][1]?.headers as Record<string, string>
    expect(headers.Authorization).toBe(`Bearer ${jeton}`)
    expect(auth.session).toBeNull()
    expect(auth.notice).toMatch(/session a expiré/)
  })

  it('une déconnexion volontaire ne montre aucun message', () => {
    act(() => {
      auth.signIn(accessToken('ADMIN'), 900)
    })
    act(() => auth.signOut())
    expect(auth.session).toBeNull()
    expect(auth.notice).toBeNull()
  })

  it("refuse un jeton qui n'est pas un jeton d'accès", () => {
    expect(() => auth.signIn('a.b.c')).toThrow()
    expect(auth.session).toBeNull()
  })
})
