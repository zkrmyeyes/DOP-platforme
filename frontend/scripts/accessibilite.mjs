#!/usr/bin/env node
// S85 - Audit d'accessibilité de l'interface, page par page, dans Chrome :
//   1. score d'accessibilité Lighthouse (axe-core) supérieur ou égal au seuil (90 par défaut), à 1440 et à 360 px ;
//   2. aucune barre de défilement horizontale de 360 à 1440 px de large ;
//   3. clavier : chaque élément atteint par Tab est visible et porte un indicateur de focus.
// Pages publiques (en français, puis quelques-unes en arabe) et espaces de chaque rôle (connexion par le formulaire). Lancé contre le serveur de développement
// avec les maquettes d'API (S83) : les espaces connectés s'affichent sans backend.
//
//   VITE_USE_MOCKS=true npm run dev            # dans un autre terminal
//   npm run accessibilite                      # ou : node scripts/accessibilite.mjs --url http://localhost:5173
//
// Options : --url, --seuil (défaut 90), --rapport (rapport HTML Lighthouse), --chrome (navigateur ; défaut :
// variable CHROME_PATH, sinon /usr/bin/google-chrome). Code de sortie 1 si une page échoue.
import { writeFile } from 'node:fs/promises'
import { parseArgs } from 'node:util'
import { startFlow } from 'lighthouse'
import puppeteer from 'puppeteer-core'

const { values: options } = parseArgs({
  options: {
    url: { type: 'string', default: 'http://localhost:5173' },
    seuil: { type: 'string', default: '90' },
    rapport: { type: 'string', default: 'accessibilite-lighthouse.html' },
    chrome: { type: 'string', default: process.env.CHROME_PATH ?? '/usr/bin/google-chrome' },
  },
})
const BASE = options.url.replace(/\/$/, '')
const SEUIL = Number(options.seuil)
const MOT_DE_PASSE = 'Maquette-2026'   // comptes de démonstration des maquettes d'API (src/mocks/donnees.ts)
const LARGEURS = [360, 768, 1024, 1440]
const TABULATIONS_MAX = 60

const PUBLIQUES = [
  ['Accueil', '/'],
  ['Connexion', '/connexion'],
  ['Inscription', '/inscription'],
  ['Mot de passe oublié', '/mot-de-passe-oublie'],
  ['Réinitialisation', '/reinitialisation'],
  ['Aide', '/aide'],
  ['Mentions légales', '/mentions-legales'],
  ['Confidentialité', '/confidentialite'],
  ['Conditions', '/conditions'],
  ['Cookies', '/cookies'],
  ['Licences', '/licences'],
  ['Désabonnement', '/desabonnement'],
  ['Suppression des données', '/suppression-donnees'],
  ['Page introuvable', '/page-inexistante'],
]
// S85 : mêmes contrôles en arabe (écriture de droite à gauche) ; la langue est un état de l'application, gardé tant
// que la page n'est pas rechargée.
const ARABE = [
  ['Accueil (arabe)', '/'],
  ['Connexion (arabe)', '/connexion'],
  ['Aide (arabe)', '/aide'],
]
const ESPACES = [
  ['declarant', [['Espace déclarant', '/espace-declarant'], ['Mes déclarations', '/declarations'],
    ['Notifications', '/notifications']]],
  ['tutelle', [['Assujettis', '/assujettis'], ['Tableau de bord (tutelle)', '/tableau-de-bord']]],
  ['magistrat', [['Dossiers', '/dossiers'], ['Tableau de bord (magistrat)', '/tableau-de-bord']]],
  ['admin', [['Comptes', '/comptes'], ["Journal d'audit", '/journal-audit']]],
]

const attendre = (ms) => new Promise((r) => setTimeout(r, ms))

/** Attend la fin des chargements : plus d'indicateur « Chargement » dans la page, puis un court délai. */
async function pageStable(page) {
  await page.waitForSelector('main', { timeout: 15_000 })
  await page.waitForFunction(() => !document.querySelector('.ds-spinner'), { timeout: 15_000 })
  await attendre(300)
}

async function allerA(page, chemin, { recharger }) {
  if (recharger) await page.goto(`${BASE}/?page=${encodeURIComponent(chemin)}#${chemin}`, { waitUntil: 'networkidle0' })
  else await page.evaluate((h) => { window.location.hash = h }, chemin)
  await pageStable(page)
}

/** Largeurs où le document déborde horizontalement (barre de défilement), en pixels. */
async function debordements(page) {
  const trouves = []
  for (const largeur of LARGEURS) {
    await page.setViewport({ width: largeur, height: 900 })
    await attendre(150)
    const exces = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    if (exces > 1) trouves.push(`${largeur} px (+${exces} px)`)
  }
  await page.setViewport({ width: 1440, height: 900 })
  return trouves
}

/** Parcours au clavier : éléments atteints par Tab sans indicateur de focus visible, ou hors de l'écran. */
async function parcoursClavier(page) {
  await page.evaluate(() => {
    document.activeElement?.blur()
    window.scrollTo(0, 0)
  })
  const problemes = []
  const vus = new Set()
  for (let i = 0; i < TABULATIONS_MAX; i++) {
    await page.keyboard.press('Tab')
    const etat = await page.evaluate(() => {
      const el = document.activeElement
      if (!el || el === document.body) return null
      const style = getComputedStyle(el)
      const r = el.getBoundingClientRect()
      const description = `${el.tagName.toLowerCase()}${el.id ? `#${el.id}` : ''} « ${(el.getAttribute('aria-label') ?? el.textContent ?? '').trim().slice(0, 40)} »`
      const contour = style.outlineStyle !== 'none' && parseFloat(style.outlineWidth) > 0
      const ombre = style.boxShadow && style.boxShadow !== 'none'
      return {
        cle: description + `@${Math.round(r.top + window.scrollY)}`,
        description,
        indicateur: Boolean(contour || ombre),
        visible: r.width > 0 && r.height > 0 && r.bottom > 0 && r.top < window.innerHeight,
      }
    })
    if (!etat) break                     // retour au document : fin du parcours
    if (vus.has(etat.cle)) break         // le parcours boucle
    vus.add(etat.cle)
    if (!etat.indicateur) problemes.push(`sans indicateur de focus : ${etat.description}`)
    if (!etat.visible) problemes.push(`hors de l'écran une fois atteint : ${etat.description}`)
  }
  return { problemes, arrets: vus.size }
}

async function seConnecter(page, compte) {
  await allerA(page, '/connexion', { recharger: true })
  await page.locator('input[type="email"]').fill(`${compte}@dop-demo.test`)
  await page.locator('input[type="password"]').fill(MOT_DE_PASSE)
  await Promise.all([
    page.waitForFunction(() => !window.location.hash.startsWith('#/connexion'), { timeout: 15_000 }),
    page.locator('button[type="submit"]').click(),
  ])
  await pageStable(page)
}

const navigateur = await puppeteer.launch({
  executablePath: options.chrome,
  headless: true,
  args: process.getuid?.() === 0 ? ['--no-sandbox'] : [],
  defaultViewport: { width: 1440, height: 900 },
})
const resultats = []
try {
  const page = await navigateur.newPage()
  const flow = await startFlow(page, {
    config: { extends: 'lighthouse:default', settings: { onlyCategories: ['accessibility'] } },
    flags: { screenEmulation: { disabled: true } },
  })

  async function auditer(nom, chemin, recharger) {
    await allerA(page, chemin, { recharger })
    const { problemes: clavier, arrets } = await parcoursClavier(page)
    const largeurs = await debordements(page)
    await flow.snapshot({ name: `${nom} (1440 px)` })
    await page.setViewport({ width: 360, height: 800 })
    await attendre(150)
    await flow.snapshot({ name: `${nom} (360 px)` })
    await page.setViewport({ width: 1440, height: 900 })
    resultats.push({ nom, chemin, clavier, arrets, largeurs })
  }

  for (const [nom, chemin] of PUBLIQUES) await auditer(nom, chemin, true)
  await allerA(page, '/', { recharger: true })
  await page.locator('button[lang="ar"]').click()
  await page.waitForFunction(() => document.documentElement.dir === 'rtl' && document.documentElement.lang === 'ar')
  for (const [nom, chemin] of ARABE) await auditer(nom, chemin, false)
  for (const [compte, pages] of ESPACES) {
    await seConnecter(page, compte)
    // navigation dans l'application : le jeton reste en mémoire (S42)
    for (const [nom, chemin] of pages) await auditer(nom, chemin, false)
  }

  const flux = await flow.createFlowResult()
  // deux instantanés par page, dans l'ordre : 1440 px puis 360 px ; le score retenu est le plus bas des deux
  resultats.forEach((r, i) => {
    const etapes = [flux.steps[2 * i], flux.steps[2 * i + 1]]
    r.score = Math.min(...etapes.map((e) => Math.round((e.lhr.categories.accessibility.score ?? 0) * 100)))
    r.audits = [...new Set(etapes.flatMap((e) => Object.values(e.lhr.audits)
      .filter((a) => a.score !== null && a.score < 1 && a.scoreDisplayMode === 'binary')
      .map((a) => a.id)))]
  })
  await writeFile(options.rapport, await flow.generateReport())
} finally {
  await navigateur.close()
}

let echecs = 0
for (const r of resultats) {
  const ok = r.score >= SEUIL && r.largeurs.length === 0 && r.clavier.length === 0
  if (!ok) echecs++
  console.log(`${ok ? 'OK    ' : 'ÉCHEC '} ${String(r.score).padStart(3)}  ${r.nom} (#${r.chemin}), ${r.arrets} arrêts au clavier`)
  if (r.audits.length) console.log(`         audits Lighthouse à corriger : ${r.audits.join(', ')}`)
  if (r.largeurs.length) console.log(`         débordement horizontal : ${r.largeurs.join(', ')}`)
  for (const p of r.clavier) console.log(`         clavier : ${p}`)
}
const min = Math.min(...resultats.map((r) => r.score))
console.log(`\n${resultats.length} pages, score d'accessibilité minimal ${min} (seuil ${SEUIL}), ${echecs} en échec.`)
console.log(`Rapport Lighthouse : ${options.rapport}`)
process.exit(echecs === 0 ? 0 : 1)
