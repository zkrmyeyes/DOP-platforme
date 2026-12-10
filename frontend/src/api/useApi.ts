import { useCallback, useEffect, useState } from 'react'
import { ApiError } from './errors'

export type EtatApi<T> =
  | { statut: 'chargement' }
  | { statut: 'ok'; donnees: T }
  | { statut: 'erreur'; message: string }

/**
 * Charge des données de l'API pour un écran : état de chargement, données ou message d'erreur, et recharger().
 * `charger` est rappelé quand une valeur de `cles` change.
 */
export function useApi<T>(charger: () => Promise<T>, cles: readonly unknown[] = []): EtatApi<T> & { recharger: () => void } {
  const [etat, setEtat] = useState<EtatApi<T>>({ statut: 'chargement' })
  const [version, setVersion] = useState(0)

  useEffect(() => {
    let actif = true
    setEtat({ statut: 'chargement' })
    charger()
      .then((donnees) => {
        if (actif) setEtat({ statut: 'ok', donnees })
      })
      .catch((error: unknown) => {
        if (actif) setEtat({ statut: 'erreur', message: error instanceof ApiError ? error.message : 'Erreur inattendue.' })
      })
    return () => {
      actif = false
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- rechargé quand les clés changent, pas à chaque rendu
  }, [version, ...cles])

  const recharger = useCallback(() => setVersion((v) => v + 1), [])
  return { ...etat, recharger }
}
