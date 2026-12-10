import { useCallback, useEffect, useState } from 'react'
import { ApiError } from './errors'
import { texte } from '../i18n'

export type EtatApi<T> =
  | { statut: 'chargement' }
  | { statut: 'ok'; donnees: T }
  | { statut: 'erreur'; message: string }

/** Mêmes clés, comparées comme les dépendances d'un effet React. */
function memesCles(a: readonly unknown[], b: readonly unknown[]): boolean {
  return a.length === b.length && a.every((v, i) => Object.is(v, b[i]))
}

/**
 * Charge des données de l'API pour un écran : état de chargement, données ou message d'erreur, et recharger().
 * `charger` est rappelé quand une valeur de `cles` change. La réponse garde les clés de sa requête : tant que les
 * clés actuelles n'ont pas reçu la leur, l'état est "chargement" (jamais les données d'une requête précédente).
 */
export function useApi<T>(charger: () => Promise<T>, cles: readonly unknown[] = []): EtatApi<T> & { recharger: () => void } {
  const [reponse, setReponse] = useState<{ cles: readonly unknown[]; etat: EtatApi<T> } | null>(null)
  const [version, setVersion] = useState(0)
  const requete = [version, ...cles]

  useEffect(() => {
    let actif = true
    const pour = [version, ...cles]
    charger()
      .then((donnees) => {
        if (actif) setReponse({ cles: pour, etat: { statut: 'ok', donnees } })
      })
      .catch((error: unknown) => {
        const message = error instanceof ApiError ? error.message : texte('erreursApi.inattendue')
        if (actif) setReponse({ cles: pour, etat: { statut: 'erreur', message } })
      })
    return () => {
      actif = false
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps -- rechargé quand les clés changent, pas à chaque rendu
  }, [version, ...cles])

  const recharger = useCallback(() => setVersion((v) => v + 1), [])
  const etat: EtatApi<T> = reponse && memesCles(reponse.cles, requete) ? reponse.etat : { statut: 'chargement' }
  return { ...etat, recharger }
}
