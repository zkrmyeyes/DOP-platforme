import type { ReactNode } from 'react'
import type { EtatApi } from '../api/useApi'
import { Alert, Button, Spinner } from '../design-system'

// Affiche l'état d'un chargement de l'API : indicateur, message d'erreur avec « Réessayer », ou le contenu.
export function Chargement<T>({
  etat,
  recharger,
  libelle = 'Chargement…',
  children,
}: {
  etat: EtatApi<T>
  recharger: () => void
  libelle?: string
  children: (donnees: T) => ReactNode
}) {
  if (etat.statut === 'chargement') return <Spinner label={libelle} />
  if (etat.statut === 'erreur')
    return (
      <Alert tone="danger" title="Chargement impossible">
        <p style={{ marginTop: 0 }}>{etat.message}</p>
        <Button variant="secondary" onClick={recharger}>
          Réessayer
        </Button>
      </Alert>
    )
  return <>{children(etat.donnees)}</>
}
