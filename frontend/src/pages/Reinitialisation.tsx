import { useState } from 'react'
import type { FormEvent } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { reinitialiserMotDePasse } from '../api/endpoints'
import { ApiError } from '../api/errors'
import { Alert, Banner, Breadcrumb, Button, Card, Field, Input } from '../design-system'
import type { LoginState } from './Login'

// S68 : nouveau mot de passe avec le lien reçu par courriel (#/reinitialisation?jeton=...). Le jeton est dans la
// partie « # » de l'adresse : il n'est jamais envoyé au serveur web, seulement à l'API dans le corps de la requête.
function Reinitialisation() {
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
      nouveau: nouveau.length < 8 ? 'Au moins 8 caractères.' : nouveau.length > 72 ? '72 caractères au plus.' : undefined,
      confirmation: confirmation !== nouveau ? 'Les deux mots de passe ne sont pas identiques.' : undefined,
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
      setRefus(error instanceof ApiError ? error.message : 'Réinitialisation impossible pour le moment. Réessayez.')
      setEnvoi(false)
    }
  }

  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: 'Nouveau mot de passe' }]} />
      <Banner title="Choisir un nouveau mot de passe" subtitle="Lien reçu par courriel, valable 30 minutes" />
      <main className="ds-container" style={{ maxWidth: '34rem' }}>
        <Card>
          {jeton.length < 32 ? (
            <Alert tone="danger" title="Lien incomplet">
              Ouvrez le lien complet reçu par courriel, ou <a href="#/mot-de-passe-oublie">faites une nouvelle demande</a>.
            </Alert>
          ) : (
            <form onSubmit={(e) => void soumettre(e)} noValidate>
              {refus && (
                <Alert tone="danger">
                  {refus} <a href="#/mot-de-passe-oublie">Nouvelle demande</a>
                </Alert>
              )}
              <Field label="Nouveau mot de passe" help="8 à 72 caractères, différent de l'ancien." error={erreurs.nouveau}>
                <Input name="nouveau" type="password" autoComplete="new-password" />
              </Field>
              <Field label="Confirmer le mot de passe" error={erreurs.confirmation}>
                <Input name="confirmation" type="password" autoComplete="new-password" />
              </Field>
              <Button type="submit" disabled={envoi}>
                {envoi ? 'Enregistrement…' : 'Enregistrer le mot de passe'}
              </Button>
            </form>
          )}
        </Card>
      </main>
    </>
  )
}

export default Reinitialisation
