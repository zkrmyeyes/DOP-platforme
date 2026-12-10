import { useState } from 'react'
import { useNavigate } from 'react-router'
import { marquerNotificationLue, marquerToutesNotificationsLues, mesNotifications } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { NotificationResponse, TypeNotification } from '../../api/types'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { NOTIFICATIONS_MAJ } from '../../components/ClocheNotifications'
import { Alert, Banner, Breadcrumb, Button, StatusBadge } from '../../design-system'
import type { StatusTone } from '../../design-system'
import { formatDateHeure } from '../../format'

const TONS: Record<TypeNotification, StatusTone> = {
  DEPOT_CONFIRME: 'success',
  OBSERVATION: 'info',
  MISE_EN_DEMEURE: 'danger',
  RAPPEL_ECHEANCE: 'warning',
}

// S49 : centre de notifications de l'utilisateur connecté (dépôt confirmé, observation, mise en demeure) ;
// S37 : rappels avant échéance (déclaration à déposer, réponse ou régularisation attendue).
function Notifications() {
  const [version, setVersion] = useState(0)
  const notifications = useApi(() => mesNotifications(), [version])
  const [erreur, setErreur] = useState<string | null>(null)
  const navigate = useNavigate()

  async function agir(operation: () => Promise<void>) {
    setErreur(null)
    try {
      await operation()
      window.dispatchEvent(new Event(NOTIFICATIONS_MAJ))
      setVersion((v) => v + 1)
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : 'Opération impossible. Réessayez.')
    }
  }

  async function ouvrir(n: NotificationResponse) {
    if (!n.lue) await agir(() => marquerNotificationLue(n.id))
    if (n.lien) navigate(n.lien)
  }

  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: 'Notifications' }]} />
      <Banner title="Notifications" subtitle="Dépôts, observations, mises en demeure et rappels d'échéance vous concernant" />
      <main className="ds-container dop-stack">
        {erreur && <Alert tone="danger">{erreur}</Alert>}
        <Chargement etat={notifications} recharger={notifications.recharger} libelle="Chargement des notifications…">
          {(liste) => {
            const nonLues = liste.filter((n) => !n.lue).length
            if (liste.length === 0) return <p>Vous n'avez aucune notification.</p>
            return (
              <>
                <div className="dop-actions">
                  <span>{nonLues === 0 ? 'Tout est lu.' : `${nonLues} notification(s) non lue(s).`}</span>
                  {nonLues > 0 && (
                    <Button variant="secondary" onClick={() => void agir(marquerToutesNotificationsLues)}>
                      Tout marquer comme lu
                    </Button>
                  )}
                </div>
                <ul className="dop-notifications">
                  {liste.map((n) => (
                    <li key={n.id} className={n.lue ? 'dop-notification' : 'dop-notification dop-notification--nouvelle'}>
                      <div className="dop-actions">
                        <StatusBadge tone={TONS[n.type]}>{n.titre}</StatusBadge>
                        {!n.lue && <StatusBadge tone="warning">Nouveau</StatusBadge>}
                        <span className="dop-muted">{formatDateHeure(n.creeLe)}</span>
                      </div>
                      <p>{n.message}</p>
                      <div className="dop-actions">
                        {n.lien && (
                          <Button variant="secondary" onClick={() => void ouvrir(n)} aria-label={`Voir le détail : ${n.titre}`}>
                            Voir le détail
                          </Button>
                        )}
                        {!n.lue && (
                          <Button
                            variant="secondary"
                            onClick={() => void agir(() => marquerNotificationLue(n.id))}
                            aria-label={`Marquer comme lue : ${n.titre}`}
                          >
                            Marquer comme lue
                          </Button>
                        )}
                      </div>
                    </li>
                  ))}
                </ul>
              </>
            )
          }}
        </Chargement>
      </main>
    </>
  )
}

export default Notifications
