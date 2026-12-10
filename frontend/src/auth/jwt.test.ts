import { describe, expect, it } from 'vitest'
import { fakeJwt } from '../test/helpers'
import { readAccessToken } from './jwt'

describe('readAccessToken', () => {
  it("lit l'e-mail, le rôle, le ressort et l'expiration", () => {
    const claims = readAccessToken(fakeJwt({ sub: 'juge@test.ma', role: 'MAGISTRAT', ressort: 'CRC_RABAT', exp: 2_000_000_000 }))
    expect(claims).toEqual({ email: 'juge@test.ma', role: 'MAGISTRAT', ressort: 'CRC_RABAT', expiresAt: 2_000_000_000_000 })
  })

  it("refuse un jeton intermédiaire (défi MFA ou enrôlement) : ce n'est pas un accès", () => {
    expect(readAccessToken(fakeJwt({ sub: 'juge@test.ma', purpose: 'mfa' }))).toBeNull()
    expect(readAccessToken(fakeJwt({ sub: 'juge@test.ma', purpose: 'mfa-enrolement', role: 'MAGISTRAT' }))).toBeNull()
  })

  it('refuse un jeton mal formé ou sans rôle connu', () => {
    expect(readAccessToken('pas-un-jeton')).toBeNull()
    expect(readAccessToken('a.!!!.c')).toBeNull()
    expect(readAccessToken(fakeJwt({ sub: 'x@test.ma', role: 'ROI' }))).toBeNull()
    expect(readAccessToken(fakeJwt({ role: 'DECLARANT' }))).toBeNull()
  })

  it('décode les caractères accentués (base64url, UTF-8)', () => {
    expect(readAccessToken(fakeJwt({ sub: 'élodie@test.ma', role: 'DECLARANT' }))?.email).toBe('élodie@test.ma')
  })
})
