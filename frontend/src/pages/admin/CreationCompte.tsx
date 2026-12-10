import { useState } from 'react'
import type { FormEvent } from 'react'
import { creerCompte } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { CreationCompteResponse, Ressort, Role } from '../../api/types'
import { Alert, Button, Card, Field, Input, Select } from '../../design-system'
import { RESSORT_LABELS, RESSORTS, ROLE_LABELS, ROLES } from './libelles'
import { riche, useT } from '../../i18n'

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

// S48 : création d'un compte (magistrat, autorité de tutelle, administrateur…) avec un mot de passe provisoire.
// Le mot de passe n'est affiché qu'une fois ; l'utilisateur en choisit un nouveau à sa première connexion.
export function CreationCompte({ onCree }: { onCree: () => void }) {
  const t = useT()
  const [email, setEmail] = useState('')
  const [role, setRole] = useState<Role>('MAGISTRAT')
  const [ressort, setRessort] = useState<'' | Ressort>('')
  const [erreurs, setErreurs] = useState<{ email?: string; ressort?: string }>({})
  const [erreur, setErreur] = useState<string | null>(null)
  const [cree, setCree] = useState<CreationCompteResponse | null>(null)
  const [envoi, setEnvoi] = useState(false)

  async function soumettre(e: FormEvent) {
    e.preventDefault()
    const champs: typeof erreurs = {}
    if (!EMAIL.test(email.trim())) champs.email = t('creationCompte.saisissezUneAdresseEMailValide')
    if (role === 'MAGISTRAT' && ressort === '') champs.ressort = t('creationCompte.choisissezLeRessortDuMagistrat')
    setErreurs(champs)
    if (Object.keys(champs).length > 0) return
    setEnvoi(true)
    setErreur(null)
    setCree(null)
    try {
      const resultat = await creerCompte(email.trim(), role, role === 'MAGISTRAT' ? (ressort as Ressort) : null)
      setCree(resultat)
      setEmail('')
      setRessort('')
      onCree()
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : t('creationCompte.creationImpossibleReessayez'))
    } finally {
      setEnvoi(false)
    }
  }

  return (
    <Card>
      <h2 id="titre-creation">{t('creationCompte.creerUnCompte')}</h2>
      {cree && (
        <Alert tone="success" title={t('creationCompte.compteCree', { email: cree.utilisateur.email })}>
          <p>
            {riche(t('creationCompte.motDePasseProvisoire', { motDePasseProvisoire: cree.motDePasseProvisoire }), [(c) => <code className="dop-secret">{c}</code>])}
          </p>
          <p>
            {t('creationCompte.transmettezLeParUnCanalSur')}
            {cree.utilisateur.role === 'MAGISTRAT' || cree.utilisateur.role === 'ADMIN'
              ? t('creationCompte.puisActiveraLaDoubleAuthentification')
              : '.'}
          </p>
          <Button variant="secondary" onClick={() => setCree(null)}>
            {t('creationCompte.jAiTransmisLeMotDe')}
          </Button>
        </Alert>
      )}
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <form noValidate onSubmit={(e) => void soumettre(e)} aria-labelledby="titre-creation" className="dop-filters">
        <Field label={t('creationCompte.adresseEMail')} error={erreurs.email}>
          <Input type="email" autoComplete="off" value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label={t('creationCompte.role')}>
          <Select value={role} onChange={(e) => setRole(e.target.value as Role)}>
            {ROLES.map((r) => (
              <option key={r} value={r}>
                {t(ROLE_LABELS[r])}
              </option>
            ))}
          </Select>
        </Field>
        {role === 'MAGISTRAT' && (
          <Field label={t('creationCompte.ressort')} error={erreurs.ressort}>
            <Select value={ressort} onChange={(e) => setRessort(e.target.value as '' | Ressort)}>
              <option value="">{t('creationCompte.choisir')}</option>
              {RESSORTS.map((r) => (
                <option key={r} value={r}>
                  {t(RESSORT_LABELS[r])}
                </option>
              ))}
            </Select>
          </Field>
        )}
        <div>
          <Button type="submit" disabled={envoi}>
            {envoi ? t('creationCompte.creation') : t('creationCompte.creerLeCompte')}
          </Button>
        </div>
      </form>
    </Card>
  )
}
