import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { activerEnrolementMfa, choisirMotDePasse, demarrerEnrolementMfa, login, verifierCodeMfa } from '../api/endpoints'
import { ApiError } from '../api/errors'
import type { LoginResponse, MfaSetupResponse } from '../api/types'
import { useAuth } from '../auth/AuthContext'
import { QrCode } from '../components/QrCode'
import { Alert, Banner, Breadcrumb, Button, Card, Field, Input, Spinner } from '../design-system'
import { riche, texte, useT } from '../i18n'

// Connexion (S42) en une à deux étapes : mot de passe, puis code à 6 chiffres si le MFA est actif (S86), ou
// activation du MFA à la première connexion d'un magistrat ou d'un administrateur (S64), ou choix du mot de passe
// d'un compte créé par un administrateur (S48).
type Etape =
  | { type: 'identifiants' }
  | { type: 'mot-de-passe'; mfaToken: string; expireLe: number }
  | { type: 'code'; mfaToken: string; expireLe: number; delaiMinutes: number }
  | { type: 'enrolement'; mfaToken: string; expireLe: number }

/** Informations passées à la page de connexion par la navigation (route protégée, inscription réussie). */
export interface LoginState {
  from?: string
  inscrit?: string
  /** S68 : mot de passe réinitialisé avec le lien reçu par courriel. */
  reinitialise?: boolean
}

const CODE_VALIDE = /^\d{6}$/
/** Erreur d'une étape « code » : code faux (on reste), délai expiré (retour au mot de passe), ou autre message. */
type ResultatCode = { type: 'code-faux' } | { type: 'expire' } | { type: 'message'; texte: string }

function analyserErreurCode(error: unknown): ResultatCode {
  if (error instanceof ApiError) {
    if (error.status === 401) {
      const corps = error.body as { error?: unknown } | null
      // « Code MFA invalide » : le code est faux ; sinon c'est le jeton intermédiaire qui est expiré ou refusé.
      return corps?.error === 'Code MFA invalide' ? { type: 'code-faux' } : { type: 'expire' }
    }
    return { type: 'message', texte: error.message }
  }
  return { type: 'message', texte: texte('connexion.reponseInattendue') }
}

function Login() {
  const t = useT()
  const { signIn, notice, clearNotice } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const state = (location.state ?? {}) as LoginState
  const [etape, setEtape] = useState<Etape>({ type: 'identifiants' })
  const [erreur, setErreur] = useState<string | null>(null)

  function terminer(reponse: LoginResponse) {
    if (!reponse.accessToken) {
      setErreur(t('connexion.reponseInattendue'))
      return
    }
    try {
      signIn(reponse.accessToken, reponse.expiresIn)
    } catch {
      setErreur(t('connexion.reponseInattendue'))
      return
    }
    navigate(state.from ?? '/', { replace: true })
  }

  function apresMotDePasse(reponse: LoginResponse) {
    clearNotice()
    setErreur(null)
    const duree = reponse.expiresIn ?? 300
    const expireLe = Date.now() + duree * 1000
    if (reponse.passwordChangeRequired && reponse.mfaToken)
      setEtape({ type: 'mot-de-passe', mfaToken: reponse.mfaToken, expireLe })
    else if (reponse.mfaRequired && reponse.mfaToken)
      setEtape({ type: 'code', mfaToken: reponse.mfaToken, expireLe, delaiMinutes: Math.max(1, Math.round(duree / 60)) })
    else if (reponse.mfaSetupRequired && reponse.mfaToken)
      setEtape({ type: 'enrolement', mfaToken: reponse.mfaToken, expireLe })
    else terminer(reponse)
  }

  function retourIdentifiants(message: string) {
    setEtape({ type: 'identifiants' })
    setErreur(message)
  }

  const titre =
    etape.type === 'enrolement'
      ? t('connexion.activerLaDoubleAuthentification')
      : etape.type === 'mot-de-passe'
        ? t('connexion.choisirVotreMotDePasse')
        : t('connexion.connexion')

  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('connexion.connexion') }]} />
      <Banner title={titre} subtitle={t('connexion.accedezAVotreEspace')} />
      <main className="ds-container" style={{ maxWidth: '36rem' }}>
        <div className="dop-stack">
          {notice && <Alert tone="warning">{notice}</Alert>}
          {state.inscrit && etape.type === 'identifiants' && !erreur && (
            <Alert tone="success" title={t('connexion.compteCree')}>
              {t('connexion.connectezVousAvecVotreAdresseE')}
            </Alert>
          )}
          {state.reinitialise && etape.type === 'identifiants' && !erreur && (
            <Alert tone="success" title={t('connexion.motDePasseModifie')}>
              {t('connexion.connectezVousAvecVotreNouveauMot')}
            </Alert>
          )}
          {erreur && <Alert tone="danger">{erreur}</Alert>}
          <Card>
            {etape.type === 'identifiants' && (
              <FormulaireIdentifiants emailInitial={state.inscrit ?? ''} onReponse={apresMotDePasse} onErreur={setErreur} />
            )}
            {etape.type === 'mot-de-passe' && (
              <NouveauMotDePasse etape={etape} onReponse={apresMotDePasse} onExpire={() => retourIdentifiants(t('connexion.delaiExpireMotDePasse'))} />
            )}
            {etape.type === 'code' && (
              <FormulaireCode etape={etape} onAcces={terminer} onExpire={() => retourIdentifiants(t('connexion.delaiExpire'))} />
            )}
            {etape.type === 'enrolement' && (
              <Enrolement etape={etape} onAcces={terminer} onExpire={retourIdentifiants} />
            )}
          </Card>
        </div>
      </main>
    </>
  )
}

function FormulaireIdentifiants({
  emailInitial,
  onReponse,
  onErreur,
}: {
  emailInitial: string
  onReponse: (reponse: LoginResponse) => void
  onErreur: (message: string | null) => void
}) {
  const t = useT()
  const [erreurs, setErreurs] = useState<{ email?: string; password?: string }>({})
  const [envoi, setEnvoi] = useState(false)

  async function soumettre(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const email = String(form.get('email') ?? '').trim()
    const password = String(form.get('password') ?? '')
    const suivantes = {
      email: email ? undefined : t('connexion.saisissezVotreAdresseEMail'),
      password: password ? undefined : t('connexion.saisissezVotreMotDePasse'),
    }
    setErreurs(suivantes)
    if (suivantes.email || suivantes.password) return
    setEnvoi(true)
    onErreur(null)
    try {
      onReponse(await login({ email, password }))
    } catch (error) {
      onErreur(error instanceof ApiError ? error.message : t('connexion.reponseInattendue'))
      setEnvoi(false)
    }
  }

  return (
    <>
      <form onSubmit={soumettre} noValidate>
        <Field label={t('connexion.adresseEMail')} error={erreurs.email}>
          <Input name="email" type="email" autoComplete="username" defaultValue={emailInitial} />
        </Field>
        <Field label={t('connexion.motDePasse')} error={erreurs.password}>
          <Input name="password" type="password" autoComplete="current-password" />
        </Field>
        <Button type="submit" disabled={envoi}>
          {envoi ? t('connexion.connexion2') : t('connexion.seConnecter')}
        </Button>
      </form>
      <p style={{ marginTop: 'var(--space-4)', marginBottom: 0 }}>
        <a href="#/mot-de-passe-oublie">{t('connexion.motDePasseOublie')}</a>
      </p>
      <p style={{ marginTop: 'var(--space-2)', marginBottom: 0 }}>
        {riche(t('connexion.pasEncoreDeCompteCreerUn'), [(c) => <a href="#/inscription">{c}</a>])}
      </p>
    </>
  )
}

/**
 * S48 : compte créé par un administrateur. Le mot de passe provisoire ne sert qu'une fois : la personne choisit le
 * sien, puis la connexion continue (activation du MFA pour un magistrat ou un administrateur).
 */
function NouveauMotDePasse({
  etape,
  onReponse,
  onExpire,
}: {
  etape: { mfaToken: string; expireLe: number }
  onReponse: (reponse: LoginResponse) => void
  onExpire: () => void
}) {
  const t = useT()
  const [erreurs, setErreurs] = useState<{ nouveau?: string; confirmation?: string }>({})
  const [refus, setRefus] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  async function soumettre(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const nouveau = String(form.get('nouveau') ?? '')
    const confirmation = String(form.get('confirmation') ?? '')
    const suivantes = {
      nouveau: nouveau.length < 8 ? t('connexion.auMoins8Caracteres') : nouveau.length > 72 ? t('connexion.n72CaracteresAuPlus') : undefined,
      confirmation: confirmation !== nouveau ? t('connexion.lesDeuxMotsDePasseNe') : undefined,
    }
    setErreurs(suivantes)
    if (suivantes.nouveau || suivantes.confirmation) return
    if (Date.now() >= etape.expireLe) return onExpire()
    setEnvoi(true)
    setRefus(null)
    try {
      onReponse(await choisirMotDePasse(etape.mfaToken, nouveau))
    } catch (error) {
      if (error instanceof ApiError && error.status === 401) return onExpire()
      setRefus(error instanceof ApiError ? error.message : t('connexion.reponseInattendue'))
      setEnvoi(false)
    }
  }

  return (
    <form onSubmit={soumettre} noValidate>
      <p style={{ marginTop: 0 }}>
        {t('connexion.votreCompteAEteCreePar')}
      </p>
      {refus && <Alert tone="danger">{refus}</Alert>}
      <Field label={t('connexion.nouveauMotDePasse')} help={t('connexion.n8A72CaracteresDifferentDu')} error={erreurs.nouveau}>
        {/* eslint-disable-next-line jsx-a11y-x/no-autofocus -- étape affichée après l'envoi du mot de passe provisoire, pas au chargement de la page */}
        <Input name="nouveau" type="password" autoComplete="new-password" autoFocus />
      </Field>
      <Field label={t('connexion.confirmerLeMotDePasse')} error={erreurs.confirmation}>
        <Input name="confirmation" type="password" autoComplete="new-password" />
      </Field>
      <Button type="submit" disabled={envoi}>
        {envoi ? t('connexion.enregistrement') : t('connexion.enregistrerEtContinuer')}
      </Button>
    </form>
  )
}

/** Champ du code à 6 chiffres, commun au défi MFA et à l'activation. */
function ChampCode({ erreur, focusInitial = false }: { erreur?: string; focusInitial?: boolean }) {
  const t = useT()
  return (
    <Field label={t('connexion.codeA6Chiffres')} help={t('connexion.afficheParVotreApplicationD')} error={erreur}>
      <Input
        name="code"
        inputMode="numeric"
        autoComplete="one-time-code"
        pattern="[0-9]*"
        maxLength={6}
        // eslint-disable-next-line jsx-a11y-x/no-autofocus -- étape affichée après l'envoi du mot de passe, pas au chargement de la page
        autoFocus={focusInitial}
        className="dop-code-input"
      />
    </Field>
  )
}

/** Lit et vérifie le code saisi ; renvoie null (avec message d'erreur) s'il est mal formé. */
function lireCode(event: FormEvent<HTMLFormElement>): string | null {
  const code = String(new FormData(event.currentTarget).get('code') ?? '').replace(/\s/g, '')
  return CODE_VALIDE.test(code) ? code : null
}

function useEnvoiCode(
  etape: { expireLe: number },
  envoyer: (code: string) => Promise<LoginResponse>,
  onAcces: (reponse: LoginResponse) => void,
  onExpire: (message: string) => void,
) {
  const t = useT()
  const [erreur, setErreur] = useState<string | undefined>()
  const [envoi, setEnvoi] = useState(false)

  async function soumettre(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const code = lireCode(event)
    if (!code) {
      setErreur(t('connexion.codeMalForme'))
      return
    }
    if (Date.now() >= etape.expireLe) {
      onExpire(t('connexion.delaiExpire'))
      return
    }
    setEnvoi(true)
    setErreur(undefined)
    try {
      onAcces(await envoyer(code))
    } catch (error) {
      const resultat = analyserErreurCode(error)
      if (resultat.type === 'expire') {
        onExpire(t('connexion.delaiExpire'))
        return
      }
      setErreur(resultat.type === 'code-faux' ? t('connexion.codeIncorrect') : resultat.texte)
      form.reset()
      setEnvoi(false)
    }
  }
  return { erreur, envoi, soumettre }
}

// S86 : saisie du code après le mot de passe, pour un compte dont le MFA est actif.
function FormulaireCode({
  etape,
  onAcces,
  onExpire,
}: {
  etape: { mfaToken: string; expireLe: number; delaiMinutes: number }
  onAcces: (reponse: LoginResponse) => void
  onExpire: (message: string) => void
}) {
  const t = useT()
  const { erreur, envoi, soumettre } = useEnvoiCode(
    etape,
    (code) => verifierCodeMfa(etape.mfaToken, code),
    onAcces,
    onExpire,
  )
  return (
    <form onSubmit={soumettre} noValidate>
      <p>
        {riche(t('connexion.votreCompteEstProtegeParLa', { delaiMinutes: etape.delaiMinutes }), [(c) => <strong>{c}</strong>])}
      </p>
      <ChampCode erreur={erreur} focusInitial />
      <Button type="submit" disabled={envoi}>
        {envoi ? t('connexion.verification') : t('connexion.validerLeCode')}
      </Button>
    </form>
  )
}

// S64 : première connexion d'un magistrat ou d'un administrateur sans MFA : QR code puis premier code.
function Enrolement({
  etape,
  onAcces,
  onExpire,
}: {
  etape: { mfaToken: string; expireLe: number }
  onAcces: (reponse: LoginResponse) => void
  onExpire: (message: string) => void
}) {
  const t = useT()
  const [setup, setSetup] = useState<MfaSetupResponse | null>(null)
  const [erreurSetup, setErreurSetup] = useState<string | null>(null)
  const demande = useRef(false)
  const { erreur, envoi, soumettre } = useEnvoiCode(
    etape,
    (code) => activerEnrolementMfa(etape.mfaToken, code),
    onAcces,
    onExpire,
  )

  // Un seul secret par enrôlement : la référence empêche un second appel (double effet du mode strict de React).
  useEffect(() => {
    if (demande.current) return
    demande.current = true
    demarrerEnrolementMfa(etape.mfaToken)
      .then(setSetup)
      .catch((error: unknown) => {
        const resultat = analyserErreurCode(error)
        if (resultat.type === 'expire') onExpire(t('connexion.delaiExpire'))
        else if (error instanceof ApiError && error.status === 409)
          onExpire(t('connexion.laDoubleAuthentificationEstDejaActivee'))
        else setErreurSetup(resultat.type === 'message' ? resultat.texte : t('connexion.reponseInattendue'))
      })
  }, [etape.mfaToken, onExpire, t])

  if (erreurSetup) return <Alert tone="danger">{erreurSetup}</Alert>
  if (!setup) return <Spinner label={t('connexion.preparationDeLaDoubleAuthentification')} />

  return (
    <form onSubmit={soumettre} noValidate>
      <p>
        {riche(t('connexion.laDoubleAuthentificationEstObligatoire'), [(c) => <strong>{c}</strong>])}
      </p>
      <ol className="dop-steps">
        <li>{t('connexion.installezUneApplicationDAuthentification')}</li>
        <li>
          {t('connexion.scannezCeQrCodeAvecL')}
          <div className="dop-qrcode-box">
            <QrCode value={setup.otpauthUri} label={t('connexion.qrCodeAScannerAvecVotre')} />
          </div>
          {riche(t('connexion.impossibleDeScannerSaisissezCetteCle', { secret: setup.secret.replace(/(.{4})/g, '$1 ').trim() }), [(c) => <code className="dop-secret">{c}</code>])}
        </li>
        <li>{t('connexion.saisissezLeCodeA6Chiffres')}</li>
      </ol>
      <ChampCode erreur={erreur} />
      <Button type="submit" disabled={envoi}>
        {envoi ? t('connexion.activation') : t('connexion.activerEtMeConnecter')}
      </Button>
    </form>
  )
}

export default Login
