import { fireEvent, render, screen, waitFor, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import type { AuditEventResponse, UserResponse } from '../../api/types'
import { mockApi } from '../../test/helpers'
import { GestionComptes } from './Comptes'
import JournalAudit from './JournalAudit'

const admin: UserResponse = { id: 1, email: 'admin@test.ma', role: 'ADMIN', ressort: null, actif: true, motDePasseProvisoire: false, mfaActif: true }
const juge: UserResponse = { id: 2, email: 'juge@test.ma', role: 'MAGISTRAT', ressort: 'CRC_RABAT', actif: true, motDePasseProvisoire: true, mfaActif: true }
const tutelle: UserResponse = { id: 3, email: 'tutelle@test.ma', role: 'AUTORITE_TUTELLE', ressort: null, actif: false, motDePasseProvisoire: false, mfaActif: false }

function saisir(libelle: string, valeur: string) {
  fireEvent.change(screen.getByLabelText(libelle), { target: { value: valeur } })
}

const ligne = (email: string) => screen.getByText(email, { selector: 'td' }).closest('tr') as HTMLElement

describe('Espace administrateur : comptes (S48)', () => {
  it('liste les comptes, leur état, et masque les actions sur son propre compte', async () => {
    mockApi({ 'GET /auth/users': [{ status: 200, body: [admin, juge, tutelle] }] })
    render(<GestionComptes moi="admin@test.ma" />)
    await screen.findByText('juge@test.ma', { selector: 'td' })
    expect(within(ligne('juge@test.ma')).getByText('Cour régionale des comptes de Rabat')).toBeDefined()
    expect(within(ligne('juge@test.ma')).getByText('Mot de passe provisoire')).toBeDefined()
    expect(within(ligne('tutelle@test.ma')).getByText('Désactivé')).toBeDefined()
    expect(within(ligne('tutelle@test.ma')).getByRole('button', { name: /Réactiver/ })).toBeDefined()
    expect(within(ligne('admin@test.ma')).queryByRole('button')).toBeNull()

    saisir('Filtrer par rôle', 'MAGISTRAT')
    expect(screen.queryByText('tutelle@test.ma', { selector: 'td' })).toBeNull()
  })

  it('crée un magistrat : ressort exigé, mot de passe provisoire affiché une fois', async () => {
    const appels = mockApi({
      'GET /auth/users': [
        { status: 200, body: [admin] },
        { status: 200, body: [admin, juge] },
      ],
      'POST /auth/users': [{ status: 201, body: { utilisateur: juge, motDePasseProvisoire: 'K7mPq2Rx9TzW4nVb' } }],
    })
    render(<GestionComptes moi="admin@test.ma" />)
    await screen.findByText('admin@test.ma', { selector: 'td' })
    saisir('Adresse e-mail', 'juge@test.ma')
    fireEvent.click(screen.getByRole('button', { name: 'Créer le compte' }))
    expect(screen.getByText('Choisissez le ressort du magistrat.')).toBeDefined()
    expect(appels.filter((a) => a.method === 'POST')).toHaveLength(0)

    saisir('Ressort', 'CRC_RABAT')
    fireEvent.click(screen.getByRole('button', { name: 'Créer le compte' }))
    expect(await screen.findByText('K7mPq2Rx9TzW4nVb')).toBeDefined()
    expect(appels.find((a) => a.method === 'POST')?.body).toEqual({ email: 'juge@test.ma', role: 'MAGISTRAT', ressort: 'CRC_RABAT' })
    await screen.findByText('juge@test.ma', { selector: 'td' })

    fireEvent.click(screen.getByRole('button', { name: "J'ai transmis le mot de passe" }))
    expect(screen.queryByText('K7mPq2Rx9TzW4nVb')).toBeNull()
  })

  it('désactive un compte après confirmation, et affiche le refus du serveur', async () => {
    const appels = mockApi({
      'GET /auth/users': [
        { status: 200, body: [admin, juge] },
        { status: 200, body: [admin, { ...juge, actif: false }] },
      ],
      'PUT /auth/users/2/statut': [
        { status: 409, body: { error: 'Opération impossible sur ce compte' } },
        { status: 200, body: { ...juge, actif: false } },
      ],
    })
    render(<GestionComptes moi="admin@test.ma" />)
    await screen.findByText('juge@test.ma', { selector: 'td' })
    fireEvent.click(within(ligne('juge@test.ma')).getByRole('button', { name: 'Désactiver juge@test.ma' }))
    fireEvent.click(screen.getByRole('button', { name: 'Confirmer la désactivation' }))
    expect(await screen.findByText('Opération impossible sur ce compte')).toBeDefined()
    fireEvent.click(screen.getByRole('button', { name: 'Confirmer la désactivation' }))
    expect(await screen.findByText('Compte juge@test.ma désactivé.')).toBeDefined()
    expect(appels.filter((a) => a.method === 'PUT').map((a) => a.body)).toEqual([{ actif: false }, { actif: false }])
    await waitFor(() => expect(within(ligne('juge@test.ma')).getByText('Désactivé')).toBeDefined())
  })

  it('change le rôle puis le ressort, et réinitialise la double authentification', async () => {
    const appels = mockApi({
      'GET /auth/users': [
        { status: 200, body: [admin, tutelle, juge] },
        { status: 200, body: [admin, tutelle, juge] },
        { status: 200, body: [admin, tutelle, juge] },
      ],
      'PUT /auth/users/3/role': [{ status: 200, body: { ...tutelle, role: 'MAGISTRAT' } }],
      'PUT /auth/users/3/ressort': [{ status: 200, body: { ...tutelle, role: 'MAGISTRAT', ressort: 'CRC_FES' } }],
      'DELETE /auth/users/2/mfa': [{ status: 204 }],
    })
    render(<GestionComptes moi="admin@test.ma" />)
    await screen.findByText('tutelle@test.ma', { selector: 'td' })
    fireEvent.click(within(ligne('tutelle@test.ma')).getByRole('button', { name: 'Modifier tutelle@test.ma' }))
    saisir('Nouveau rôle', 'MAGISTRAT')
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer' }))
    expect(screen.getByText('Choisissez le ressort du magistrat.')).toBeDefined()
    saisir('Ressort du magistrat', 'CRC_FES')
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer' }))
    expect(await screen.findByText('Compte tutelle@test.ma mis à jour.')).toBeDefined()
    expect(appels.filter((a) => a.method === 'PUT').map((a) => [a.path, a.body])).toEqual([
      ['/auth/users/3/role', { role: 'MAGISTRAT' }],
      ['/auth/users/3/ressort', { ressort: 'CRC_FES' }],
    ])

    await screen.findByText('juge@test.ma', { selector: 'td' })
    fireEvent.click(within(ligne('juge@test.ma')).getByRole('button', { name: 'Réinitialiser la double authentification de juge@test.ma' }))
    fireEvent.click(screen.getByRole('button', { name: 'Confirmer la réinitialisation' }))
    expect(await screen.findByText('Double authentification de juge@test.ma réinitialisée.')).toBeDefined()
    expect(appels.some((a) => a.method === 'DELETE' && a.path === '/auth/users/2/mfa')).toBe(true)
  })
})

function evenement(sequence: number, surcharges: Partial<AuditEventResponse> = {}): AuditEventResponse {
  return {
    sequence, occurredAt: '2026-12-09T10:00:00Z', actor: 'juge@test.ma', actorRole: 'MAGISTRAT', action: 'LOGIN',
    resource: null, outcome: 'SUCCESS', sourceIp: '10.0.0.1', service: 'auth-service', details: null,
    previousHash: 'a', hash: 'b', ...surcharges,
  }
}

describe("Espace administrateur : journal d'audit (S48)", () => {
  it('affiche les événements, filtre par auteur et pagine', async () => {
    const pleine = Array.from({ length: 50 }, (_, i) => evenement(100 - i))
    const appels = mockApi({
      'GET /audit/events?page=0&size=50': [{ status: 200, body: pleine }],
      'GET /audit/events?actor=juge%40test.ma&page=0&size=50': [{ status: 200, body: pleine }],
      'GET /audit/events?actor=juge%40test.ma&page=1&size=50': [{ status: 200, body: [evenement(50, { outcome: 'FAILURE', action: 'MFA_VERIFY' })] }],
    })
    render(<JournalAudit />)
    expect(await screen.findByText('50 événement(s), du plus récent au plus ancien')).toBeDefined()
    saisir('Auteur (adresse e-mail)', 'juge@test.ma')
    fireEvent.click(screen.getByRole('button', { name: 'Filtrer' }))
    await waitFor(() => expect(appels).toHaveLength(2))
    fireEvent.click(await screen.findByRole('button', { name: 'Page suivante' }))
    expect(await screen.findByText('MFA_VERIFY')).toBeDefined()
    expect(screen.getByText('FAILURE')).toBeDefined()
    expect((screen.getByRole('button', { name: 'Page suivante' }) as HTMLButtonElement).disabled).toBe(true)
  })

  it("vérifie l'intégrité et signale la première entrée en anomalie", async () => {
    mockApi({
      'GET /audit/events?page=0&size=50': [{ status: 200, body: [] }],
      'GET /audit/events/verify': [
        { status: 200, body: { valid: true, checked: 12, firstBrokenSequence: null, reason: null, headHash: 'abc123' } },
        { status: 200, body: { valid: false, checked: 4, firstBrokenSequence: 5, reason: 'Empreinte incohérente.', headHash: 'def' } },
      ],
    })
    render(<JournalAudit />)
    expect(await screen.findByText('Aucun événement pour ces critères.')).toBeDefined()
    fireEvent.click(screen.getByRole('button', { name: "Vérifier l'intégrité" }))
    expect(await screen.findByText('Journal intègre')).toBeDefined()
    expect(screen.getByText('abc123')).toBeDefined()
    fireEvent.click(screen.getByRole('button', { name: "Vérifier l'intégrité" }))
    expect(await screen.findByText('Anomalie détectée dans le journal')).toBeDefined()
    expect(screen.getByText(/Première entrée en anomalie : n° 5/)).toBeDefined()
  })
})

describe('Espace administrateur : réinitialisation du mot de passe (S68)', () => {
  it('génère un mot de passe provisoire affiché une seule fois', async () => {
    const appels = mockApi({
      'GET /auth/users': [
        { status: 200, body: [admin, juge] },
        { status: 200, body: [admin, juge] },
      ],
      'PUT /auth/users/2/mot-de-passe': [{ status: 200, body: { utilisateur: juge, motDePasseProvisoire: 'Zx8Pq2Rm4Tk7Wn9B' } }],
    })
    render(<GestionComptes moi="admin@test.ma" />)
    await screen.findByText('juge@test.ma', { selector: 'td' })
    fireEvent.click(within(ligne('juge@test.ma')).getByRole('button', { name: 'Réinitialiser le mot de passe de juge@test.ma' }))
    expect(screen.getByText(/cessera de fonctionner immédiatement/)).toBeDefined()
    fireEvent.click(screen.getByRole('button', { name: 'Générer un mot de passe provisoire' }))
    expect(await screen.findByText('Zx8Pq2Rm4Tk7Wn9B')).toBeDefined()
    fireEvent.click(screen.getByRole('button', { name: "J'ai transmis le mot de passe" }))
    expect(await screen.findByText('Mot de passe de juge@test.ma réinitialisé.')).toBeDefined()
    expect(screen.queryByText('Zx8Pq2Rm4Tk7Wn9B')).toBeNull()
    expect(appels.filter((a) => a.method === 'PUT').map((a) => a.path)).toEqual(['/auth/users/2/mot-de-passe'])
  })
})
