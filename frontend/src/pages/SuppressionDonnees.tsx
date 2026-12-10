import { useState } from 'react'
import type { FormEvent } from 'react'
import { Alert, Banner, Breadcrumb, Button, Card, CheckboxField, Field, Input, Modal } from '../design-system'
import { riche, useT } from '../i18n'

// Maquette : l'appel à l'API n'existe pas encore (voir README : endpoint de suppression à prévoir côté backend).
function SuppressionDonnees() {
  const t = useT()
  const [errors, setErrors] = useState<{ email?: string; confirm?: string }>({})
  const [confirming, setConfirming] = useState(false)
  const [sent, setSent] = useState(false)

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const email = String(form.get('email') ?? '')
    const next: typeof errors = {}
    if (!/^\S+@\S+\.\S+$/.test(email)) next.email = t('suppressionDonnees.saisissezLAdresseEMailDe')
    if (form.get('confirm') !== 'on') next.confirm = t('suppressionDonnees.cochezLaCasePourConfirmerQue')
    setErrors(next)
    if (Object.keys(next).length === 0) setConfirming(true)
  }

  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('suppressionDonnees.supprimerMesDonnees') }]} />
      <Banner title={t('suppressionDonnees.supprimerMesDonnees')} subtitle={t('suppressionDonnees.demandezLaSuppressionDeVotreCompte')} />
      <main className="ds-container" style={{ maxWidth: '40rem' }}>
        <p>
          {riche(t('suppressionDonnees.vousPouvezDemanderLaSuppressionDe'), [(c) => <a href="#/confidentialite">{c}</a>])}
        </p>
        <Card>
          {sent ? (
            <Alert tone="success" title={t('suppressionDonnees.demandeEnregistree')}>
              {t('suppressionDonnees.nousAvonsBienRecuVotreDemande')}
            </Alert>
          ) : (
            <form onSubmit={handleSubmit} noValidate>
              <Field label={t('suppressionDonnees.adresseEMailDeVotreCompte')} help={t('suppressionDonnees.nousNeDemandonsRienDAutre')} error={errors.email}>
                <Input name="email" type="email" autoComplete="email" />
              </Field>
              <CheckboxField
                name="confirm"
                label={t('suppressionDonnees.jeComprendsQueCetteSuppressionEst')}
                error={errors.confirm}
              />
              <Button type="submit" variant="danger">
                {t('suppressionDonnees.demanderLaSuppression')}
              </Button>
            </form>
          )}
        </Card>
        <div style={{ marginTop: 'var(--space-4)' }}>
          <Alert tone="info">{t('suppressionDonnees.maquetteLaDemandeNEstPas')}</Alert>
        </div>

        <Modal
          open={confirming}
          onClose={() => setConfirming(false)}
          title={t('suppressionDonnees.confirmerLaSuppression')}
          footer={
            <>
              <Button variant="secondary" onClick={() => setConfirming(false)}>
                {t('suppressionDonnees.annuler')}
              </Button>
              <Button
                variant="danger"
                onClick={() => {
                  setConfirming(false)
                  setSent(true)
                }}
              >
                {t('suppressionDonnees.confirmerLaSuppression2')}
              </Button>
            </>
          }
        >
          <p>{t('suppressionDonnees.cetteActionEstDefinitiveVotreCompte')}</p>
        </Modal>
      </main>
    </>
  )
}

export default SuppressionDonnees
