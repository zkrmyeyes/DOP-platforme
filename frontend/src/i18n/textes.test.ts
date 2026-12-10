// @vitest-environment node
import ts from 'typescript'
import { describe, expect, it } from 'vitest'
import { fr } from './fr'

// S85 (DODP-99) : les textes de l'interface sont dans le catalogue de traductions (fr.ts), jamais écrits en dur
// dans un composant. Ce test lit le code source de l'application et signale tout texte affichable qui n'en vient pas.
// Hors périmètre : les tests, les maquettes d'API (S83), le catalogue lui-même et la page de démonstration du design
// system (/ui), réservée aux développeurs.
const SOURCES = import.meta.glob<string>(
  [
    '../**/*.{ts,tsx}',
    '!../**/*.test.{ts,tsx}',
    '!../mocks/**',
    '!../test/**',
    '!./**',
    '!../pages/UiGuide.tsx',
    '!../vite-env.d.ts',
  ],
  { query: '?raw', import: 'default', eager: true },
)

/** Textes en dur admis, avec leur raison : ce ne sont pas des textes de l'interface. */
const PERMIS: Record<string, string> = {
  'Bearer {}': "schéma d'authentification HTTP (en-tête Authorization)",
  'AB123456;Alaoui;Sara;sara.alaoui@exemple.ma;Chef de service;Ministère X;15/03/2026;FONCTIONNAIRE_ETAT;CRC_RABAT':
    "exemple de ligne du fichier CSV attendu (données d'exemple, montrées telles quelles)",
}

// Attributs JSX qui portent des valeurs techniques (classes, routes, codes), pas du texte.
const ATTRIBUTS_TECHNIQUES = new Set([
  'className', 'id', 'to', 'href', 'type', 'name', 'autoComplete', 'variant', 'tone', 'role', 'inputMode', 'lang', 'dir',
  'htmlFor', 'value', 'key', 'scope', 'rel', 'target', 'accept', 'pattern', 'src', 'width', 'height', 'viewBox', 'd',
  'fill', 'stroke', 'strokeLinecap', 'strokeLinejoin', 'transform', 'xmlns', 'focusable', 'policyHref', 'helpHref',
  'aria-current', 'aria-live', 'aria-hidden', 'aria-controls', 'aria-describedby', 'aria-labelledby', 'aria-haspopup',
  'aria-sort', 'aria-autocomplete', 'aria-expanded', 'aria-pressed', 'aria-invalid', 'aria-required', 'enterKeyHint',
  'autoCapitalize', 'spellCheck', 'dateTime', 'loading', 'decoding', 'size', 'level',
])
// Appels dont les chaînes ne sont pas affichées : clés du catalogue, erreurs de programmation, journal de la console.
const APPELS_TECHNIQUES = new Set(['t', 'traduire', 'texte', 'Error', 'TypeError', 'log', 'warn', 'error', 'info', 'debug'])

/** Une chaîne qui se lit comme du texte (phrase, mot avec majuscule ou accent), pas comme un code ou une classe CSS. */
export function ressembleAUnTexte(valeur: string): boolean {
  const s = valeur.trim()
  if (!/\p{L}/u.test(s)) return false
  if (/^[A-Z0-9_]+$/.test(s)) return false // code d'énumération
  if (/^[#/.]|:\/\//.test(s)) return false // route, URL
  if (!/\s/.test(s) && /\//.test(s)) return false // type MIME, fuseau horaire (Africa/Casablanca)
  if (/^[\w{}-]+\.(pdf|csv|png|jpe?g|json|txt)$/i.test(s)) return false // nom de fichier
  if (/^\p{Lu}\p{Ll}+(\p{Lu}\p{Ll}*)+$/u.test(s)) return false // identifiant (ApiError, AbortError)
  if (/^[A-Z][a-z]+(-[A-Z][a-z]+)+$/.test(s)) return false // en-tête HTTP (Content-Disposition)
  const mots = s.split(/\s+/)
  if (mots.every((m) => /^[a-z0-9]+[-_][\w-]*$|^0$/.test(m))) return false // classes CSS (0 : paramètre)
  return mots.length > 1 || /^\p{Lu}\p{Ll}/u.test(s) || /[^\p{ASCII}]/u.test(s)
}

function nomAppel(appel: ts.CallExpression | ts.NewExpression): string {
  const e = appel.expression
  if (ts.isIdentifier(e)) return e.text
  if (ts.isPropertyAccessExpression(e)) return e.name.text
  return ''
}

/** Contextes où une chaîne n'est pas affichée : modules, types, clés, comparaisons, appels techniques, attributs. */
function contexteTechnique(n: ts.Node): boolean {
  const p = n.parent
  if (ts.isImportDeclaration(p) || ts.isExportDeclaration(p) || ts.isLiteralTypeNode(p) || ts.isExternalModuleReference(p)) return true
  if ((ts.isPropertyAssignment(p) || ts.isPropertySignature(p)) && p.name === n) return true
  if (ts.isElementAccessExpression(p) && p.argumentExpression === n) return true
  if (ts.isCaseClause(p)) return true
  if (ts.isBinaryExpression(p) && [ts.SyntaxKind.EqualsEqualsEqualsToken, ts.SyntaxKind.ExclamationEqualsEqualsToken].includes(p.operatorToken.kind)) return true
  if ((ts.isCallExpression(p) || ts.isNewExpression(p)) && p.arguments?.includes(n as ts.Expression) && APPELS_TECHNIQUES.has(nomAppel(p))) return true
  if (ts.isJsxAttribute(p)) {
    const nom = p.name.getText()
    return ATTRIBUTS_TECHNIQUES.has(nom) || nom.startsWith('data-')
  }
  if (ts.isJsxExpression(p) && ts.isJsxAttribute(p.parent)) return contexteTechnique(p)
  if (ts.isConditionalExpression(p) && p.condition !== n) return contexteTechnique(p)
  if (ts.isParenthesizedExpression(p)) return contexteTechnique(p)
  return false
}

/** Valeur d'une table de libellés (LABELS, LIBELLES, MESSAGES...) : un texte, même d'un seul mot en minuscules. */
function dansUnTableDeLibelles(n: ts.StringLiteral | ts.NoSubstitutionTemplateLiteral): boolean {
  const p = n.parent
  if (!ts.isPropertyAssignment(p) || p.initializer !== n || !ts.isObjectLiteralExpression(p.parent)) return false
  const declaration = p.parent.parent
  const nom = ts.isVariableDeclaration(declaration) ? declaration.name.getText() : ''
  return /LABEL|LIBELLE|MESSAGE|TEXTE|TITRE/i.test(nom) && /\p{L}/u.test(n.text) && !/^\w+(\.\w+)+$/.test(n.text)
}

export interface TexteEnDur {
  ligne: number
  texte: string
}

/** Textes affichables écrits en dur dans un fichier source. */
export function textesEnDur(nomFichier: string, source: string): TexteEnDur[] {
  const fichier = ts.createSourceFile(nomFichier, source, ts.ScriptTarget.Latest, true,
    nomFichier.endsWith('.tsx') ? ts.ScriptKind.TSX : ts.ScriptKind.TS)
  const trouves: TexteEnDur[] = []
  const signaler = (n: ts.Node, texte: string) => {
    if (Object.hasOwn(PERMIS, texte)) return
    trouves.push({ ligne: fichier.getLineAndCharacterOfPosition(n.getStart(fichier)).line + 1, texte })
  }
  const visiter = (n: ts.Node) => {
    if (ts.isJsxText(n)) {
      const texte = n.text.replace(/\s+/g, ' ').trim()
      if (/\p{L}/u.test(texte)) signaler(n, texte)
    } else if ((ts.isStringLiteral(n) || ts.isNoSubstitutionTemplateLiteral(n)) && !contexteTechnique(n) &&
      (ressembleAUnTexte(n.text) || dansUnTableDeLibelles(n))) {
      signaler(n, n.text)
    } else if (ts.isTemplateExpression(n) && !contexteTechnique(n)) {
      const texte = n.head.text + n.templateSpans.map((s) => '{}' + s.literal.text).join('')
      // un paramètre compte comme un chiffre : « {} déclaré(s) » est un texte, « {} {} » ou « ds-btn--{} » non
      if (ressembleAUnTexte(texte.replace(/\{\}/g, '0'))) signaler(n, texte)
    }
    ts.forEachChild(n, visiter)
  }
  visiter(fichier)
  return trouves
}

describe('textes de l’interface (S85)', () => {
  it('aucun texte affichable n’est écrit en dur hors du catalogue de traductions', () => {
    const fichiers = Object.keys(SOURCES)
    expect(fichiers.length).toBeGreaterThan(50)
    const constats = fichiers.flatMap((f) =>
      textesEnDur(f, SOURCES[f]).map(({ ligne, texte }) => `${f.replace('../', 'src/')}:${ligne} « ${texte} »`),
    )
    expect(constats).toEqual([])
  })

  it('le contrôle repère un texte en dur, mais pas les codes, classes, routes et clés', () => {
    const source = `
      const LIBELLES = { OK: 'valide', KO: 'dossier.refuse' }
      export function Exemple({ etat }: { etat: string }) {
        const t = (cle: string) => cle
        if (etat === 'Code inconnu') throw new Error('Erreur de programmation')
        return (
          <section className="ds-card dop-stack" aria-label="Résumé du dossier">
            <h2>Titre écrit en dur</h2>
            <p title={etat === 'ok' ? 'Tout va bien' : t('dossier.erreur')}>{t('dossier.texte')}</p>
            <a href="#/aide" data-role="lien">{\`\${etat} déclaré(s)\`}</a>
            <span role="status">{'A_VENIR'}</span>
          </section>
        )
      }`
    expect(textesEnDur('Exemple.tsx', source).map((c) => c.texte)).toEqual([
      'valide',
      'Résumé du dossier',
      'Titre écrit en dur',
      'Tout va bien',
      '{} déclaré(s)',
    ])
  })

  it('chaque clé du catalogue est utilisée par l’application', () => {
    const cles: string[] = []
    const parcourir = (objet: object, prefixe: string) => {
      for (const [nom, valeur] of Object.entries(objet)) {
        if (typeof valeur === 'string') cles.push(prefixe + nom)
        else parcourir(valeur as object, `${prefixe}${nom}.`)
      }
    }
    parcourir(fr, '')
    const code = Object.values(SOURCES).join('\n')
    expect(cles.length).toBeGreaterThan(800)
    expect(cles.filter((cle) => !code.includes(`'${cle}'`))).toEqual([])
  })
})
