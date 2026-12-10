import { texte } from '../i18n'

/** Propose l'enregistrement d'un fichier reçu de l'API (récépissé, pièce) sans l'ouvrir dans un nouvel onglet. */
export function enregistrerFichier(blob: Blob, nom: string): void {
  const url = URL.createObjectURL(blob)
  const lien = document.createElement('a')
  lien.href = url
  lien.download = nom
  document.body.appendChild(lien)
  lien.click()
  lien.remove()
  // laisse le temps au navigateur de lire le fichier avant de libérer la mémoire
  window.setTimeout(() => URL.revokeObjectURL(url), 10_000)
}

/** 1536 -> "1,5 Ko" ; 2097152 -> "2 Mo". */
export function tailleLisible(octets: number): string {
  if (octets < 1024) return texte('tailles.octets', { taille: octets })
  const ko = octets / 1024
  if (ko < 1024) return texte('tailles.ko', { taille: ko.toLocaleString('fr-FR', { maximumFractionDigits: 1 }) })
  return texte('tailles.mo', { taille: (ko / 1024).toLocaleString('fr-FR', { maximumFractionDigits: 1 }) })
}

const MONTANT = new Intl.NumberFormat('fr-MA', { style: 'currency', currency: 'MAD', maximumFractionDigits: 2 })

/** 1250000.5 -> "1 250 000,50 MAD" (format marocain). */
export function montant(valeur: number | null | undefined): string {
  return valeur === null || valeur === undefined ? '—' : MONTANT.format(valeur)
}
