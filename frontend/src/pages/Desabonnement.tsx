import { useState } from 'react'
import { Alert, Banner, Breadcrumb, Button, Card } from '../design-system'
import { useT } from '../i18n'

// Maquette : l'appel à l'API n'existe pas encore (voir README : endpoint de désabonnement à prévoir côté notification-service).
function Desabonnement() {
  const t = useT()
  const [subscribed, setSubscribed] = useState(true)

  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('desabonnement.seDesabonnerDesEMails') }]} />
      <Banner title={t('desabonnement.seDesabonnerDesEMails')} subtitle={t('desabonnement.gerezLesRappelsQueVousRecevez')} />
      <main className="ds-container" style={{ maxWidth: '40rem' }}>
        <Card title={t('desabonnement.rappelsDEcheanceParEMail')} niveau={2}>
          <p>
            {t('desabonnement.vousRecevezDesRappelsAvantL')}
          </p>
          {subscribed ? (
            <Button variant="danger" onClick={() => setSubscribed(false)}>
              {t('desabonnement.meDesabonner')}
            </Button>
          ) : (
            <>
              <Alert tone="success" title={t('desabonnement.vousEtesDesabonne')}>
                {t('desabonnement.vousNeRecevrezPlusDE')}
              </Alert>
              <p style={{ marginTop: 'var(--space-4)' }}>{t('desabonnement.unClicParErreur')}</p>
              <Button variant="secondary" onClick={() => setSubscribed(true)}>
                {t('desabonnement.meReabonner')}
              </Button>
            </>
          )}
        </Card>
        <div style={{ marginTop: 'var(--space-4)' }}>
          <Alert tone="info">
            {t('desabonnement.maquetteLeDesabonnementNEstPas')}
          </Alert>
        </div>
      </main>
    </>
  )
}

export default Desabonnement
