import { useState } from 'react'
import type { FormEvent } from 'react'
import { demanderReinitialisation } from '../api/endpoints'
import { ApiError } from '../api/errors'
import { Alert, Banner, Breadcrumb, Button, Card, Field, Input } from '../design-system'
import { useT } from '../i18n'

// S68 : demande d'un lien de réinitialisation. Le message est le même que le compte existe ou non.
function MotDePasseOublie() {
  const t = useT()
  const [erreur, setErreur] = useState<string | undefined>()
  const [refus, setRefus] = useState<string | null>(null)
  const [envoye, setEnvoye] = useState(false)
  const [envoi, setEnvoi] = useState(false)

  async function soumettre(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const email = String(new FormData(event.currentTarget).get('email') ?? '').trim()
    if (!/^\S+@\S+\.\S+$/.test(email)) {
      setErreur(t('motDePasseOublie.saisissezUneAdresseEMailValide'))
      return
    }
    setErreur(undefined)
    setRefus(null)
    setEnvoi(true)
    try {
      await demanderReinitialisation(email)
      setEnvoye(true)
    } catch (error) {
      setRefus(error instanceof ApiError ? error.message : t('motDePasseOublie.demandeImpossiblePourLeMomentReessayez'))
    } finally {
      setEnvoi(false)
    }
  }

  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('motDePasseOublie.connexion'), href: '#/connexion' }, { label: t('motDePasseOublie.motDePasseOublie') }]} />
      <Banner title={t('motDePasseOublie.motDePasseOublie')} subtitle={t('motDePasseOublie.recevezUnLienPourChoisirUn')} />
      <main className="ds-container" style={{ maxWidth: '34rem' }}>
        <Card>
          {envoye ? (
            <Alert tone="success" title={t('motDePasseOublie.demandeEnregistree')}>
              <p>
                {t('motDePasseOublie.siUnCompteActifCorrespondA')}
              </p>
              <p>
                {t('motDePasseOublie.rienRecuVerifiezVosCourriersIndesirables')}
              </p>
            </Alert>
          ) : (
            <form onSubmit={(e) => void soumettre(e)} noValidate>
              <p>{t('motDePasseOublie.saisissezLAdresseEMailDe')}</p>
              {refus && <Alert tone="danger">{refus}</Alert>}
              <Field label={t('motDePasseOublie.adresseEMail')} error={erreur}>
                <Input name="email" type="email" autoComplete="username" />
              </Field>
              <Button type="submit" disabled={envoi}>
                {envoi ? t('motDePasseOublie.envoi') : t('motDePasseOublie.recevoirUnLien')}
              </Button>
            </form>
          )}
          <p style={{ marginBottom: 0 }}>
            <a href="#/connexion">{t('motDePasseOublie.retourALaConnexion')}</a>
          </p>
        </Card>
      </main>
    </>
  )
}

export default MotDePasseOublie
