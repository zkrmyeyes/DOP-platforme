import { createContext, Fragment, useCallback, useContext } from 'react'
import type { ReactNode } from 'react'
import { ar } from './ar'
import { fr } from './fr'

// S85 (DODP-99) : textes de l'interface dans des fichiers de traductions. fr.ts est le catalogue de référence,
// complet ; ar.ts est partiel : une clé qu'il ne traduit pas s'affiche en français. Ajouter une langue : un fichier
// sur le modèle de ar.ts (type CataloguePartiel), puis une entrée dans CATALOGUES et dans le sélecteur de langue.
// Les textes arabes sont une première version à faire relire par un locuteur natif.
export type Lang = 'fr' | 'ar'

type Elargi<T> = { readonly [K in keyof T]: T[K] extends string ? string : Elargi<T[K]> }
type Partiel<T> = { readonly [K in keyof T]?: T[K] extends string ? string : Partiel<T[K]> }
type Chemins<T, P extends string = ''> = {
  [K in keyof T & string]: T[K] extends string ? `${P}${K}` : Chemins<T[K], `${P}${K}.`>
}[keyof T & string]

/** Forme du catalogue de référence (mêmes clés que fr.ts, textes quelconques). */
export type Catalogue = Elargi<typeof fr>
/** Catalogue d'une autre langue : n'importe quel sous-ensemble des clés du français. */
export type CataloguePartiel = Partiel<Catalogue>
/** Clé d'un texte : « espace.cle », par exemple « connexion.seConnecter » ou « libelles.role.ADMIN ». */
export type Cle = Chemins<Catalogue>
export type Parametres = Readonly<Record<string, string | number>>
export type Traduire = (cle: Cle, parametres?: Parametres) => string

const CATALOGUES: Record<Lang, CataloguePartiel> = { fr, ar }

function lire(catalogue: CataloguePartiel, cle: string): string | undefined {
  let valeur: unknown = catalogue
  for (const partie of cle.split('.')) {
    if (typeof valeur !== 'object' || valeur === null || !Object.hasOwn(valeur, partie)) return undefined
    valeur = (valeur as Record<string, unknown>)[partie]
  }
  return typeof valeur === 'string' ? valeur : undefined
}

// Isolement « de gauche à droite » (U+2066 ... U+2069) : un texte français affiché faute de traduction dans une page
// écrite de droite à gauche garde son ordre de lecture (« Que souhaitez-vous faire ? » et non « ? Que souhaitez... »).
const DEBUT_LTR = '\u2066'
const FIN_ISOLEMENT = '\u2069'

/** Texte d'une clé dans une langue (en français si la traduction manque) ; « {nom} » reçoit le paramètre « nom ». */
export function traduire(lang: Lang, cle: Cle, parametres?: Parametres): string {
  const traduit = lire(CATALOGUES[lang], cle)
  let texte = traduit ?? lire(fr, cle) ?? cle
  if (parametres) {
    texte = texte.replace(/\{(\w+)\}/g, (tout, nom: string) => (Object.hasOwn(parametres, nom) ? String(parametres[nom]) : tout))
  }
  return traduit === undefined && lang === 'ar' ? DEBUT_LTR + texte + FIN_ISOLEMENT : texte
}

// Langue affichée, pour le code qui n'est pas un composant (messages d'erreur du client d'API) : lue au moment
// où le message est produit, jamais au chargement du module.
let langueAffichee: Lang = 'fr'

export function definirLangueAffichee(lang: Lang): void {
  langueAffichee = lang
}

/** Texte dans la langue affichée, hors des composants React (dans un composant, utiliser useT). */
export function texte(cle: Cle, parametres?: Parametres): string {
  return traduire(langueAffichee, cle, parametres)
}

/**
 * Texte avec balises numérotées, par exemple « Lisez la <0>politique</0>. » : la balise n est rendue par rendus[n]
 * (lien, mise en valeur). La phrase reste entière dans le catalogue, l'ordre des mots peut changer d'une langue à l'autre.
 */
export function riche(texte: string, rendus: ReadonlyArray<(contenu: string) => ReactNode>): ReactNode {
  const morceaux: ReactNode[] = []
  let position = 0
  for (const m of texte.matchAll(/<(\d+)>(.*?)<\/\1>/gs)) {
    const debut = m.index
    if (debut > position) morceaux.push(texte.slice(position, debut))
    const rendu = rendus[Number(m[1])]
    morceaux.push(<Fragment key={debut}>{rendu ? rendu(m[2]) : m[2]}</Fragment>)
    position = debut + m[0].length
  }
  if (position < texte.length) morceaux.push(texte.slice(position))
  return morceaux
}

interface LangState {
  lang: Lang
  setLang: (lang: Lang) => void
}

export const LangContext = createContext<LangState>({ lang: 'fr', setLang: () => {} })

export function useLang(): LangState {
  return useContext(LangContext)
}

/** Fonction de traduction de la langue courante ; le composant est rendu à nouveau quand la langue change. */
export function useT(): Traduire {
  const { lang } = useLang()
  return useCallback<Traduire>((cle, parametres) => traduire(lang, cle, parametres), [lang])
}
