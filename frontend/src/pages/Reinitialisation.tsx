import { useState } from 'react'
import type { FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { reinitialiserMotDePasse } from '../api/endpoints'
import { ApiError } from '../api/errors'
import { Alert, Banner, Breadcrumb, Button, Card, Field, Input } from '../design-system'
import type { LoginState } from './Login'
import { riche, useT } from '../i18n'

// S68 : nouveau mot de passe avec le lien reçu par courriel (#/reinitialisation?jeton=...). Le jeton est dans la
// partie « # » de l'adresse : il n'est jamais envoyé au serveur web, seulement à l'API dans le corps de la requête.
function Reinitialisation() {
  const t = useT()
  const [params] = useSearchParams()
  const jeton = params.get('jeton') ?? ''
  const navigate = useNavigate()
  const [erreurs, setErreurs] = useState<{ nouveau?: string; confirmation?: string }>({})
  const [refus, setRefus] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  async function soumettre(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const nouveau = String(form.get('nouveau') ?? '')
    const confirmation = String(form.get('confirmation') ?? '')
    const suivantes = {
      nouveau: nouveau.length < 8 ? t('reinitialisation.auMoins8Caracteres') : nouveau.length > 72 ? t('reinitialisation.n72CaracteresAuPlus') : undefined,
      confirmation: confirmation !== nouveau ? t('reinitialisation.lesDeuxMotsDePasseNe') : undefined,
    }
    setErreurs(suivantes)
    if (suivantes.nouveau || suivantes.confirmation) return
    setEnvoi(true)
    setRefus(null)
    try {
      await reinitialiserMotDePasse(jeton, nouveau)
      const state: LoginState = { reinitialise: true }
      navigate('/connexion', { state, replace: true })
    } catch (error) {
      setRefus(error instanceof ApiError ? error.message : t('reinitialisation.reinitialisationImpossiblePourLeMoment'))
      setEnvoi(false)
    }
  }

  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('reinitialisation.nouveauMotDePasse') }]} />
      <Banner title={t('reinitialisation.choisirUnNouveauMotDePasse')} subtitle={t('reinitialisation.lienRecuParCourrielValable30')} />
      <main className="ds-container" style={{ maxWidth: '34rem' }}>
        <Card>
          {jeton.length < 32 ? (
            <Alert tone="danger" title={t('reinitialisation.lienIncomplet')}>
              {riche(t('reinitialisation.ouvrezLeLienCompletRecuPar'), [(c) => <a href="#/mot-de-passe-oublie">{c}</a>])}
            </Alert>
          ) : (
            <form onSubmit={(e) => void soumettre(e)} noValidate>
              {refus && (
                <Alert tone="danger">
                  {refus} <a href="#/mot-de-passe-oublie">{t('reinitialisation.nouvelleDemande')}</a>
                </Alert>
              )}
              <Field label={t('reinitialisation.nouveauMotDePasse')} help={t('reinitialisation.n8A72CaracteresDifferentDe')} error={erreurs.nouveau}>
                <Input name="nouveau" type="password" autoComplete="new-password" />
              </Field>
              <Field label={t('reinitialisation.confirmerLeMotDePasse')} error={erreurs.confirmation}>
                <Input name="confirmation" type="password" autoComplete="new-password" />
              </Field>
              <Button type="submit" disabled={envoi}>
                {envoi ? t('reinitialisation.enregistrement') : t('reinitialisation.enregistrerLeMotDePasse')}
              </Button>
            </form>
          )}
        </Card>
      </main>
    </>
  )
}

export default Reinitialisation
