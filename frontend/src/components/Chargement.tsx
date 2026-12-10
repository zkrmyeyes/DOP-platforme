import type { ReactNode } from 'react'
import type { EtatApi } from '../api/useApi'
import { Alert, Button, Spinner } from '../design-system'
import { useT } from '../i18n'

// Affiche l'état d'un chargement de l'API : indicateur, message d'erreur avec « Réessayer », ou le contenu.
export function Chargement<T>({
  etat,
  recharger,
  libelle,
  children,
}: {
  etat: EtatApi<T>
  recharger: () => void
  libelle?: string
  children: (donnees: T) => ReactNode
}) {
  const t = useT()
  if (etat.statut === 'chargement') return <Spinner label={libelle ?? t('commun.chargement')} />
  if (etat.statut === 'erreur')
    return (
      <Alert tone="danger" title={t('chargement.chargementImpossible')}>
        <p style={{ marginTop: 0 }}>{etat.message}</p>
        <Button variant="secondary" onClick={recharger}>
          {t('chargement.reessayer')}
        </Button>
      </Alert>
    )
  return <>{children(etat.donnees)}</>
}
