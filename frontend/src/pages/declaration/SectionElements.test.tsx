import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import { mockApi } from '../../test/helpers'
import { nombre, SectionElements, valider } from './SectionElements'
import { SECTION_IMMOBILIERS } from './sections'

describe('Saisie des montants', () => {
  it('accepte la virgule et les espaces, refuse plus de deux décimales', () => {
    expect(nombre('1 250 000')).toBe(1250000)
    expect(nombre('85,50')).toBe(85.5)
    expect(nombre('12,345')).toBeNaN()
    expect(nombre('abc')).toBeNaN()
  })

  it('signale les champs obligatoires, les montants nuls et les dates futures', () => {
    const champs = [
      { nom: 'valeur', libelle: 'sectionsDeclaration.colonneValeur' as const, type: 'montant' as const },
      { nom: 'date', libelle: 'sectionsDeclaration.dateDeNaissance' as const, type: 'date-passee' as const },
      { nom: 'nom', libelle: 'sectionsDeclaration.nom' as const, type: 'texte' as const, max: 3 },
    ]
    expect(valider(champs, {})).toEqual({
      valeur: 'Ce champ est obligatoire.',
      date: 'Ce champ est obligatoire.',
      nom: 'Ce champ est obligatoire.',
    })
    const erreurs = valider(champs, { valeur: '0', date: '2999-01-01', nom: 'trop long' })
    expect(erreurs.valeur).toBe('La valeur doit être supérieure à 0.')
    expect(erreurs.date).toBe('La date doit être dans le passé.')
    expect(erreurs.nom).toBe('3 caractères maximum.')
  })
})

describe('Section biens immobiliers', () => {
  function remplir(libelle: string, valeur: string) {
    fireEvent.change(screen.getByLabelText(libelle), { target: { value: valeur } })
  }

  it('n’envoie rien tant que le bien est incomplet, puis enregistre et recharge la liste', async () => {
    const bien = { id: 1, adresse: '12 rue des Orangers, Rabat', superficie: 120.5, valeur: 1500000, modeAcquisition: 'ACHAT' }
    const appels = mockApi({
      'GET /declarations/7/biens-immobiliers': [
        { status: 200, body: [] },
        { status: 200, body: [bien] },
      ],
      'POST /declarations/7/biens-immobiliers': [{ status: 201, body: bien }],
    })
    const saisie = vi.fn()
    render(<SectionElements config={SECTION_IMMOBILIERS} declarationId={7} lectureSeule={false} onSaisieEnCours={saisie} />)
    expect(await screen.findByText('Aucun bien immobilier déclaré')).toBeDefined()

    fireEvent.click(screen.getByRole('button', { name: 'Ajouter un bien immobilier' }))
    remplir('Adresse du bien', bien.adresse)
    expect(saisie).toHaveBeenLastCalledWith(true)
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer' }))
    expect(screen.getAllByText('Ce champ est obligatoire.')).toHaveLength(3)
    expect(appels.filter((a) => a.method === 'POST')).toHaveLength(0)

    remplir('Superficie (m²)', '120,5')
    remplir('Valeur (MAD)', '1 500 000')
    fireEvent.change(screen.getByLabelText('Mode d’acquisition'), { target: { value: 'ACHAT' } })
    fireEvent.click(screen.getByRole('button', { name: 'Enregistrer' }))

    expect(await screen.findByText(bien.adresse)).toBeDefined()
    expect(appels.find((a) => a.method === 'POST')?.body).toEqual({
      adresse: bien.adresse,
      superficie: 120.5,
      valeur: 1500000,
      modeAcquisition: 'ACHAT',
    })
    expect(saisie).toHaveBeenLastCalledWith(false)
  })

  it('demande confirmation avant de supprimer un bien', async () => {
    const bien = { id: 3, adresse: 'Lot 4, Fès', superficie: 300, valeur: 800000, modeAcquisition: 'HERITAGE' }
    const appels = mockApi({
      'GET /declarations/7/biens-immobiliers': [
        { status: 200, body: [bien] },
        { status: 200, body: [] },
      ],
      'DELETE /declarations/7/biens-immobiliers/3': [{ status: 204 }],
    })
    render(<SectionElements config={SECTION_IMMOBILIERS} declarationId={7} lectureSeule={false} onSaisieEnCours={vi.fn()} />)
    fireEvent.click(await screen.findByRole('button', { name: 'Supprimer' }))
    expect(appels.some((a) => a.method === 'DELETE')).toBe(false)
    fireEvent.click(screen.getByRole('button', { name: 'Oui, supprimer' }))
    expect(await screen.findByText('Aucun bien immobilier déclaré')).toBeDefined()
    expect(appels.some((a) => a.method === 'DELETE')).toBe(true)
  })

  it('en lecture seule, ni ajout ni modification', async () => {
    mockApi({ 'GET /declarations/7/biens-immobiliers': [{ status: 200, body: [] }] })
    render(<SectionElements config={SECTION_IMMOBILIERS} declarationId={7} lectureSeule onSaisieEnCours={vi.fn()} />)
    await screen.findByText('Aucun bien immobilier déclaré')
    expect(screen.queryByRole('button', { name: 'Ajouter un bien immobilier' })).toBeNull()
  })
})
