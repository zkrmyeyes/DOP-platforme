import { useEffect, useState } from 'react'
import { nombreNotificationsNonLues } from '../api/endpoints'

/** Événement émis par le centre de notifications quand des notifications sont lues : la cloche se met à jour. */
export const NOTIFICATIONS_MAJ = 'dop:notifications-maj'

const INTERVALLE_MS = 60_000

/**
 * S49 : lien vers le centre de notifications, avec le nombre de notifications non lues.
 * Rafraîchi à chaque changement de page, toutes les minutes et après une lecture. Une erreur réseau laisse la cloche
 * sans compteur : elle ne doit jamais gêner la navigation.
 */
export function ClocheNotifications({ page, libelle, nonLuesLibelle }: { page: string; libelle: string; nonLuesLibelle: string }) {
  const [nombre, setNombre] = useState(0)

  useEffect(() => {
    let actif = true
    const charger = () =>
      nombreNotificationsNonLues()
        .then((r) => actif && setNombre(r.nombre))
        .catch(() => actif && setNombre(0))
    void charger()
    const minuterie = window.setInterval(() => void charger(), INTERVALLE_MS)
    window.addEventListener(NOTIFICATIONS_MAJ, charger)
    return () => {
      actif = false
      window.clearInterval(minuterie)
      window.removeEventListener(NOTIFICATIONS_MAJ, charger)
    }
  }, [page])

  const texte = nombre > 0 ? `${libelle}, ${nombre} ${nonLuesLibelle}` : libelle
  return (
    <a href="#/notifications" className="dop-cloche" aria-label={texte} title={texte}>
      <svg aria-hidden="true" viewBox="0 0 24 24" width="22" height="22" focusable="false">
        <path
          fill="currentColor"
          d="M12 22a2.5 2.5 0 0 0 2.45-2h-4.9A2.5 2.5 0 0 0 12 22Zm7-6V11a7 7 0 0 0-5.5-6.84V3.5a1.5 1.5 0 0 0-3 0v.66A7 7 0 0 0 5 11v5l-2 2v1h18v-1l-2-2Z"
        />
      </svg>
      {nombre > 0 && (
        <span className="dop-cloche__badge" aria-hidden="true">
          {nombre > 99 ? '99+' : nombre}
        </span>
      )}
    </a>
  )
}
