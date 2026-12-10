import { useAuth } from '../auth/AuthContext'
import { accueilDuRole } from '../auth/navigation'
import { ROLE_LABELS } from '../auth/roles'
import { Banner, ButtonLink } from '../design-system'
import { useT } from '../i18n'

// S43 : connecté, mais avec un rôle qui ne donne pas accès à cette page.
function AccesRefuse() {
  const t = useT()
  const { session } = useAuth()
  return (
    <>
      <Banner title={t('accesRefuse.accesRefuse')} subtitle={t('accesRefuse.cettePageNEstPasAccessible')} />
      <main className="ds-container">
        <p>
          {session
            ? t('accesRefuse.vousEtesConnecteEnTantQue', { role: t(ROLE_LABELS[session.role]).toLowerCase() })
            : t('accesRefuse.connectezVousAvecUnCompteAutorise')}
        </p>
        <div className="ds-actions">
          <ButtonLink href={`#${session ? accueilDuRole(session.role) : '/'}`}>{t('accesRefuse.retourAMonEspace')}</ButtonLink>
        </div>
      </main>
    </>
  )
}

export default AccesRefuse
