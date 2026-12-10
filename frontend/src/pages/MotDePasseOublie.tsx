import { useState } from 'react'
import type { FormEvent } from 'react'
import { demanderReinitialisation } from '../api/endpoints'
import { ApiError } from '../api/errors'
import { Alert, Banner, Breadcrumb, Button, Card, Field, Input } from '../design-system'

// S68 : demande d'un lien de réinitialisation. Le message est le même que le compte existe ou non.
function MotDePasseOublie() {
  const [erreur, setErreur] = useState<string | undefined>()
  const [refus, setRefus] = useState<string | null>(null)
  const [envoye, setEnvoye] = useState(false)
  const [envoi, setEnvoi] = useState(false)

  async function soumettre(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const email = String(new FormData(event.currentTarget).get('email') ?? '').trim()
    if (!/^\S+@\S+\.\S+$/.test(email)) {
      setErreur('Saisissez une adresse e-mail valide.')
      return
    }
    setErreur(undefined)
    setRefus(null)
    setEnvoi(true)
    try {
      await demanderReinitialisation(email)
      setEnvoye(true)
    } catch (error) {
      setRefus(error instanceof ApiError ? error.message : 'Demande impossible pour le moment. Réessayez.')
    } finally {
      setEnvoi(false)
    }
  }

  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: 'Connexion', href: '#/connexion' }, { label: 'Mot de passe oublié' }]} />
      <Banner title="Mot de passe oublié" subtitle="Recevez un lien pour choisir un nouveau mot de passe" />
      <main className="ds-container" style={{ maxWidth: '34rem' }}>
        <Card>
          {envoye ? (
            <Alert tone="success" title="Demande enregistrée">
              <p>
                Si un compte actif correspond à cette adresse, un courriel vient de lui être envoyé. Le lien est valable
                30 minutes et ne sert qu'une fois.
              </p>
              <p>
                Rien reçu ? Vérifiez vos courriers indésirables, ou demandez à l'administrateur de réinitialiser votre mot
                de passe.
              </p>
            </Alert>
          ) : (
            <form onSubmit={(e) => void soumettre(e)} noValidate>
              <p>Saisissez l'adresse e-mail de votre compte.</p>
              {refus && <Alert tone="danger">{refus}</Alert>}
              <Field label="Adresse e-mail" error={erreur}>
                <Input name="email" type="email" autoComplete="username" />
              </Field>
              <Button type="submit" disabled={envoi}>
                {envoi ? 'Envoi…' : 'Recevoir un lien'}
              </Button>
            </form>
          )}
          <p style={{ marginBottom: 0 }}>
            <a href="#/connexion">Retour à la connexion</a>
          </p>
        </Card>
      </main>
    </>
  )
}

export default MotDePasseOublie
