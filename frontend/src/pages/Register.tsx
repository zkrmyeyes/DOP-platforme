import { useState } from 'react'
import type { FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { register } from '../api/endpoints'
import { ApiError } from '../api/errors'
import { Alert, Banner, Breadcrumb, Button, Card, CheckboxField, Field, Input } from '../design-system'
import type { LoginState } from './Login'
import { riche, useT } from '../i18n'

interface FormErrors {
  email?: string
  password?: string
  confirm?: string
  age?: string
  terms?: string
}

// Inscription (S42) : POST /auth/register puis page de connexion. Données demandées : uniquement l'e-mail et le
// mot de passe (minimisation). Aucune date de naissance : l'âge s'atteste par une case à cocher.
function Register() {
  const t = useT()
  const navigate = useNavigate()
  const [errors, setErrors] = useState<FormErrors>({})
  const [serverError, setServerError] = useState<string | null>(null)
  const [sending, setSending] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const email = String(form.get('email') ?? '')
    const password = String(form.get('password') ?? '')
    const confirm = String(form.get('confirm') ?? '')
    const next: FormErrors = {}
    if (!/^\S+@\S+\.\S+$/.test(email)) next.email = t('inscription.saisissezUneAdresseEMailValide')
    if (password.length < 8 || password.length > 72) next.password = t('inscription.leMotDePasseDoitContenir')
    if (confirm !== password) next.confirm = t('inscription.lesDeuxMotsDePasseNe')
    if (form.get('age') !== 'on') next.age = t('inscription.ceServiceEstReserveAuxPersonnes')
    if (form.get('terms') !== 'on') next.terms = t('inscription.vousDevezAccepterLesConditionsEt')
    setErrors(next)
    if (Object.keys(next).length > 0) return
    setSending(true)
    setServerError(null)
    try {
      await register({ email: email.trim(), password })
      const state: LoginState = { inscrit: email.trim().toLowerCase() }
      navigate('/connexion', { state })
    } catch (error) {
      setServerError(error instanceof ApiError ? error.message : t('inscription.inscriptionImpossiblePourLeMoment'))
      setSending(false)
    }
  }

  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('inscription.creerUnCompte') }]} />
      <Banner title={t('inscription.creerUnCompte')} subtitle={t('inscription.inscrivezVousPourAccederAVotre')} />
      <main className="ds-container" style={{ maxWidth: '34rem' }}>
        <Card>
          <p>{t('inscription.nousNeDemandonsQueVotreAdresse')}</p>
          <form onSubmit={handleSubmit} noValidate>
            <Field label={t('inscription.adresseEMail')} error={errors.email}>
              <Input name="email" type="email" autoComplete="email" />
            </Field>
            <Field label={t('inscription.motDePasse')} help={t('inscription.entre8Et72Caracteres')} error={errors.password}>
              <Input name="password" type="password" autoComplete="new-password" />
            </Field>
            <Field label={t('inscription.confirmationDuMotDePasse')} error={errors.confirm}>
              <Input name="confirm" type="password" autoComplete="new-password" />
            </Field>

            <CheckboxField name="age" label={t('inscription.jeConfirmeAvoir18AnsOu')} error={errors.age} />
            <CheckboxField
              name="terms"
              error={errors.terms}
              label={
                <>
                  {riche(t('inscription.jAiLuEtJAccepte'), [(c) => <a href="#/conditions" target="_blank" rel="noopener noreferrer">{c}</a>, (c) => <a href="#/confidentialite" target="_blank" rel="noopener noreferrer">{c}</a>])}
                </>
              }
            />
            <CheckboxField name="emails" label={t('inscription.jeSouhaiteRecevoirDesRappelsD')} />

            <Button type="submit" disabled={sending}>
              {sending ? t('inscription.creationDuCompte') : t('inscription.creerMonCompte')}
            </Button>
          </form>
          <p style={{ marginTop: 'var(--space-4)', marginBottom: 0 }}>
            {riche(t('inscription.dejaInscritSeConnecter'), [(c) => <a href="#/connexion">{c}</a>])}
          </p>
        </Card>
        {serverError && (
          <div style={{ marginTop: 'var(--space-4)' }}>
            <Alert tone="danger">{serverError}</Alert>
          </div>
        )}
      </main>
    </>
  )
}

export default Register
