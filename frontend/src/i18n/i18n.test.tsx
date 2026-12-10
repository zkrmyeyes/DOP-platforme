import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { ar } from './ar'
import { fr } from './fr'
import { definirLangueAffichee, LangContext, riche, texte, traduire, useT } from '.'
import type { Lang } from '.'

// S85 (DODP-99) : catalogue français de référence, arabe partiel avec repli sur le français.

type Arbre = { readonly [cle: string]: string | Arbre }

function feuilles(arbre: Arbre, prefixe = ''): [string, string][] {
  return Object.entries(arbre).flatMap(([nom, valeur]) =>
    typeof valeur === 'string' ? [[prefixe + nom, valeur] as [string, string]] : feuilles(valeur, `${prefixe}${nom}.`),
  )
}

const marques = (s: string) => [...s.matchAll(/\{\w+\}|<\/?\d+>/g)].map((m) => m[0]).sort()

describe('catalogues de traductions', () => {
  const textesFr = new Map(feuilles(fr as Arbre))
  const textesAr = feuilles(ar as Arbre)

  it('le français est complet : aucun texte vide', () => {
    expect(textesFr.size).toBeGreaterThan(800)
    expect([...textesFr].filter(([, v]) => v.trim() === '')).toEqual([])
  })

  it("l'arabe ne contient que des clés du français, avec les mêmes paramètres et balises", () => {
    expect(textesAr.length).toBeGreaterThan(40)
    for (const [cle, valeur] of textesAr) {
      expect(textesFr.has(cle), `clé inconnue du français : ${cle}`).toBe(true)
      expect(valeur.trim(), cle).not.toBe('')
      expect(marques(valeur), cle).toEqual(marques(textesFr.get(cle) ?? ''))
    }
  })
})

describe('traduire', () => {
  afterEach(() => definirLangueAffichee('fr'))

  it('donne le texte de la langue demandée', () => {
    expect(traduire('fr', 'navigation.connexion')).toBe('Connexion')
    expect(traduire('ar', 'navigation.connexion')).toBe('تسجيل الدخول')
  })

  it("se replie sur le français quand l'arabe n'a pas la clé, isolé pour garder le sens de lecture", () => {
    expect(ar.connexion?.codeIncorrect).toBeUndefined()
    expect(traduire('ar', 'connexion.codeIncorrect')).toBe(`\u2066${fr.connexion.codeIncorrect}\u2069`)
    expect(traduire('ar', 'comptes.compteReactive', { email: 'a@b.ma' })).toBe('\u2066Compte a@b.ma réactivé.\u2069')
    expect(traduire('fr', 'connexion.codeIncorrect')).toBe(fr.connexion.codeIncorrect)
  })

  it('remplace les paramètres et laisse visibles ceux qui manquent', () => {
    expect(traduire('fr', 'comptes.compteReactive', { email: 'a@b.ma' })).toBe('Compte a@b.ma réactivé.')
    expect(traduire('fr', 'sectionElements.caracteresMaximum', { max: 300 })).toBe('300 caractères maximum.')
    expect(traduire('fr', 'comptes.compteReactive')).toBe('Compte {email} réactivé.')
  })

  it('hors des composants, texte() suit la langue affichée', () => {
    expect(texte('navigation.accueil')).toBe('Accueil')
    definirLangueAffichee('ar')
    expect(texte('navigation.accueil')).toBe('الرئيسية')
  })
})

describe('riche', () => {
  it('rend les balises numérotées avec les éléments fournis, dans l’ordre de la phrase', () => {
    render(
      <p data-testid="phrase">
        {riche('Lisez la <0>politique</0> puis <1>validez</1>.', [
          (c) => <a href="#/confidentialite">{c}</a>,
          (c) => <strong>{c}</strong>,
        ])}
      </p>,
    )
    expect(screen.getByTestId('phrase')).toHaveTextContent('Lisez la politique puis validez.')
    expect(screen.getByRole('link', { name: 'politique' })).toHaveAttribute('href', '#/confidentialite')
    expect(screen.getByText('validez').tagName).toBe('STRONG')
  })

  it('garde le texte d’une balise sans rendu', () => {
    render(<p data-testid="phrase">{riche('Texte <0>simple</0>', [])}</p>)
    expect(screen.getByTestId('phrase')).toHaveTextContent('Texte simple')
  })
})

describe('useT', () => {
  function Titre() {
    const t = useT()
    return <h1>{t('accueil.titre')}</h1>
  }

  it('affiche la langue du contexte et suit son changement', () => {
    const avec = (lang: Lang) => (
      <LangContext.Provider value={{ lang, setLang: () => {} }}>
        <Titre />
      </LangContext.Provider>
    )
    const { rerender } = render(avec('fr'))
    expect(screen.getByRole('heading')).toHaveTextContent('Déclarez votre patrimoine en ligne')
    rerender(avec('ar'))
    expect(screen.getByRole('heading')).toHaveTextContent('صرّح بممتلكاتك عبر الإنترنت')
  })
})
