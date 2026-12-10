// Mise en forme des valeurs reçues de l'API (dates ISO 8601) pour l'affichage en français.

/** "2027-03-31" ou "2027-03-31T10:00:00Z" -> "31/03/2027" ; valeur vide ou invalide -> "—". */
export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '—'
  const jour = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso)
  if (jour) return `${jour[3]}/${jour[2]}/${jour[1]}`
  const date = new Date(iso)
  return Number.isNaN(date.getTime()) ? '—' : date.toLocaleDateString('fr-FR', { timeZone: 'Africa/Casablanca' })
}

/** Date et heure (fuseau du Maroc), pour les horodatages. */
export function formatDateHeure(iso: string | null | undefined): string {
  if (!iso) return '—'
  const date = new Date(iso)
  return Number.isNaN(date.getTime())
    ? '—'
    : date.toLocaleString('fr-FR', { timeZone: 'Africa/Casablanca', dateStyle: 'short', timeStyle: 'short' })
}
