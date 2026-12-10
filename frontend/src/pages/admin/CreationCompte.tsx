import { useState } from 'react'
import type { FormEvent } from 'react'
import { creerCompte } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { CreationCompteResponse, Ressort, Role } from '../../api/types'
import { Alert, Button, Card, Field, Input, Select } from '../../design-system'
import { RESSORT_LABELS, RESSORTS, ROLE_LABELS, ROLES } from './libelles'

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

// S48 : création d'un compte (magistrat, autorité de tutelle, administrateur…) avec un mot de passe provisoire.
// Le mot de passe n'est affiché qu'une fois ; l'utilisateur en choisit un nouveau à sa première connexion.
export function CreationCompte({ onCree }: { onCree: () => void }) {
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
    if (!EMAIL.test(email.trim())) champs.email = 'Saisissez une adresse e-mail valide.'
    if (role === 'MAGISTRAT' && ressort === '') champs.ressort = 'Choisissez le ressort du magistrat.'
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
      setErreur(error instanceof ApiError ? error.message : 'Création impossible. Réessayez.')
    } finally {
      setEnvoi(false)
    }
  }

  return (
    <Card>
      <h2 id="titre-creation">Créer un compte</h2>
      {cree && (
        <Alert tone="success" title={`Compte créé : ${cree.utilisateur.email}`}>
          <p>
            Mot de passe provisoire : <code className="dop-secret">{cree.motDePasseProvisoire}</code>
          </p>
          <p>
            Transmettez-le par un canal sûr, hors de la plateforme. Il ne sera plus affiché : l'utilisateur choisira son
            propre mot de passe à la première connexion
            {cree.utilisateur.role === 'MAGISTRAT' || cree.utilisateur.role === 'ADMIN'
              ? ', puis activera la double authentification.'
              : '.'}
          </p>
          <Button variant="secondary" onClick={() => setCree(null)}>
            J'ai transmis le mot de passe
          </Button>
        </Alert>
      )}
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <form noValidate onSubmit={(e) => void soumettre(e)} aria-labelledby="titre-creation" className="dop-filters">
        <Field label="Adresse e-mail" error={erreurs.email}>
          <Input type="email" autoComplete="off" value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label="Rôle">
          <Select value={role} onChange={(e) => setRole(e.target.value as Role)}>
            {ROLES.map((r) => (
              <option key={r} value={r}>
                {ROLE_LABELS[r]}
              </option>
            ))}
          </Select>
        </Field>
        {role === 'MAGISTRAT' && (
          <Field label="Ressort" error={erreurs.ressort}>
            <Select value={ressort} onChange={(e) => setRessort(e.target.value as '' | Ressort)}>
              <option value="">Choisir…</option>
              {RESSORTS.map((r) => (
                <option key={r} value={r}>
                  {RESSORT_LABELS[r]}
                </option>
              ))}
            </Select>
          </Field>
        )}
        <div>
          <Button type="submit" disabled={envoi}>
            {envoi ? 'Création…' : 'Créer le compte'}
          </Button>
        </div>
      </form>
    </Card>
  )
}
