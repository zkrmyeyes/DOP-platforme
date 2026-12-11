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
import { useT } from '../../i18n'

const TONS: Record<TypeNotification, StatusTone> = {
  DEPOT_CONFIRME: 'success',
  OBSERVATION: 'info',
  MISE_EN_DEMEURE: 'danger',
  RAPPEL_ECHEANCE: 'warning',
  ECARTS_DETECTES: 'warning',
}

// S49 : centre de notifications de l'utilisateur connecté (dépôt confirmé, observation, mise en demeure) ;
// S37 : rappels avant échéance (déclaration à déposer, réponse ou régularisation attendue) ;
// S32 : écarts détectés par le rapprochement, pour les magistrats du ressort du dossier.
function Notifications() {
  const t = useT()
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
      setErreur(error instanceof ApiError ? error.message : t('notifications.operationImpossibleReessayez'))
    }
  }

  async function ouvrir(n: NotificationResponse) {
    if (!n.lue) await agir(() => marquerNotificationLue(n.id))
    if (n.lien) navigate(n.lien)
  }

  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('notifications.notifications') }]} />
      <Banner title={t('notifications.notifications')} subtitle={t('notifications.depotsObservationsMisesEnDemeureEt')} />
      <main className="ds-container dop-stack">
        {erreur && <Alert tone="danger">{erreur}</Alert>}
        <Chargement etat={notifications} recharger={notifications.recharger} libelle={t('notifications.chargementDesNotifications')}>
          {(liste) => {
            const nonLues = liste.filter((n) => !n.lue).length
            if (liste.length === 0) return <p>{t('notifications.vousNAvezAucuneNotification')}</p>
            return (
              <>
                <div className="dop-actions">
                  <span>{nonLues === 0 ? t('notifications.toutEstLu') : t('notifications.notificationSNonLueS', { nonLues })}</span>
                  {nonLues > 0 && (
                    <Button variant="secondary" onClick={() => void agir(marquerToutesNotificationsLues)}>
                      {t('notifications.toutMarquerCommeLu')}
                    </Button>
                  )}
                </div>
                <ul className="dop-notifications">
                  {liste.map((n) => (
                    <li key={n.id} className={n.lue ? 'dop-notification' : 'dop-notification dop-notification--nouvelle'}>
                      <div className="dop-actions">
                        <StatusBadge tone={TONS[n.type]}>{n.titre}</StatusBadge>
                        {!n.lue && <StatusBadge tone="warning">{t('notifications.nouveau')}</StatusBadge>}
                        <span className="dop-muted">{formatDateHeure(n.creeLe)}</span>
                      </div>
                      <p>{n.message}</p>
                      <div className="dop-actions">
                        {n.lien && (
                          <Button variant="secondary" onClick={() => void ouvrir(n)} aria-label={t('notifications.voirLeDetail2', { titre: n.titre })}>
                            {t('notifications.voirLeDetail')}
                          </Button>
                        )}
                        {!n.lue && (
                          <Button
                            variant="secondary"
                            onClick={() => void agir(() => marquerNotificationLue(n.id))}
                            aria-label={t('notifications.marquerCommeLue2', { titre: n.titre })}
                          >
                            {t('notifications.marquerCommeLue')}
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
