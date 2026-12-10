import { useState } from 'react'
import {
  reinitialiserMotDePasseCompte,
  changerRessortCompte,
  changerRoleCompte,
  changerStatutCompte,
  listerComptes,
  reinitialiserMfaCompte,
} from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { Ressort, Role, UserResponse } from '../../api/types'
import { useApi } from '../../api/useApi'
import { useAuth } from '../../auth/AuthContext'
import { Chargement } from '../../components/Chargement'
import { Alert, Banner, Breadcrumb, Button, Field, Input, Modal, Select, StatusBadge, Table } from '../../design-system'
import { CreationCompte } from './CreationCompte'
import { RESSORT_LABELS, RESSORTS, ROLE_LABELS, ROLES, ROLES_MFA_OBLIGATOIRE } from './libelles'

// Espace administrateur (S48) : comptes et rôles. S65 : aucun accès au contenu des déclarations.
function Comptes() {
  const { session } = useAuth()
  return <GestionComptes moi={session?.email ?? null} />
}

type Action =
  | { type: 'modifier'; compte: UserResponse }
  | { type: 'statut'; compte: UserResponse }
  | { type: 'mfa'; compte: UserResponse }
  | { type: 'motdepasse'; compte: UserResponse }

export function GestionComptes({ moi }: { moi: string | null }) {
  const [version, setVersion] = useState(0)
  const comptes = useApi(listerComptes, [version])
  const [action, setAction] = useState<Action | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const recharger = () => setVersion((v) => v + 1)

  function termine(texte: string) {
    setAction(null)
    setMessage(texte)
    recharger()
  }

  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: 'Comptes' }]} />
      <Banner title="Gestion des comptes" subtitle="Création des comptes, rôles, ressorts et accès" />
      <main className="ds-container dop-stack">
        <CreationCompte onCree={recharger} />
        <section aria-labelledby="titre-comptes">
          <h2 id="titre-comptes">Comptes</h2>
          {message && <Alert tone="success">{message}</Alert>}
          <Chargement etat={comptes} recharger={comptes.recharger} libelle="Chargement des comptes…">
            {(liste) => <ListeComptes liste={liste} moi={moi} onAction={(a) => { setMessage(null); setAction(a) }} />}
          </Chargement>
        </section>
      </main>
      {action?.type === 'modifier' && (
        <ModifierCompte compte={action.compte} onClose={() => setAction(null)} onFait={termine} />
      )}
      {action?.type === 'statut' && (
        <ConfirmerStatut compte={action.compte} onClose={() => setAction(null)} onFait={termine} />
      )}
      {action?.type === 'mfa' && <ConfirmerMfa compte={action.compte} onClose={() => setAction(null)} onFait={termine} />}
      {action?.type === 'motdepasse' && (
        <ReinitialiserMotDePasse compte={action.compte} onClose={() => setAction(null)} onFait={termine} />
      )}
    </>
  )
}

function ListeComptes({ liste, moi, onAction }: { liste: UserResponse[]; moi: string | null; onAction: (a: Action) => void }) {
  const [search, setSearch] = useState('')
  const [role, setRole] = useState<'' | Role>('')
  const rows = liste.filter(
    (c) => (role === '' || c.role === role) && c.email.toLowerCase().includes(search.trim().toLowerCase()),
  )
  return (
    <>
      <div className="dop-filters">
        <Field label="Rechercher un compte">
          <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Adresse e-mail" />
        </Field>
        <Field label="Filtrer par rôle">
          <Select value={role} onChange={(e) => setRole(e.target.value as '' | Role)}>
            <option value="">Tous</option>
            {ROLES.map((r) => (
              <option key={r} value={r}>
                {ROLE_LABELS[r]}
              </option>
            ))}
          </Select>
        </Field>
      </div>
      {rows.length === 0 ? (
        <p>Aucun compte ne correspond à ces critères.</p>
      ) : (
        <Table caption={`${rows.length} compte(s)`}>
          <thead>
            <tr>
              <th scope="col">Adresse e-mail</th>
              <th scope="col">Rôle</th>
              <th scope="col">État</th>
              <th scope="col">
                <span className="ds-visually-hidden">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {rows.map((c) => {
              const soiMeme = moi !== null && c.email.toLowerCase() === moi.toLowerCase()
              return (
                <tr key={c.id}>
                  <td>
                    {c.email}
                    {soiMeme && <div className="dop-muted">Votre compte</div>}
                  </td>
                  <td>
                    {ROLE_LABELS[c.role]}
                    {c.ressort && <div className="dop-muted">{RESSORT_LABELS[c.ressort]}</div>}
                  </td>
                  <td>
                    <div className="dop-actions">
                      {c.actif === false ? (
                        <StatusBadge tone="danger">Désactivé</StatusBadge>
                      ) : (
                        <StatusBadge tone="success">Actif</StatusBadge>
                      )}
                      {c.motDePasseProvisoire && <StatusBadge tone="warning">Mot de passe provisoire</StatusBadge>}
                      {c.mfaActif ? (
                        <StatusBadge tone="info">Double authentification</StatusBadge>
                      ) : (
                        ROLES_MFA_OBLIGATOIRE.includes(c.role) && (
                          <StatusBadge tone="warning">Double authentification à activer</StatusBadge>
                        )
                      )}
                    </div>
                  </td>
                  <td>
                    {!soiMeme && (
                      <div className="dop-actions">
                        <Button
                          variant="secondary"
                          onClick={() => onAction({ type: 'modifier', compte: c })}
                          aria-label={`Modifier ${c.email}`}
                        >
                          Modifier
                        </Button>
                        <Button
                          variant="secondary"
                          onClick={() => onAction({ type: 'statut', compte: c })}
                          aria-label={`${c.actif === false ? 'Réactiver' : 'Désactiver'} ${c.email}`}
                        >
                          {c.actif === false ? 'Réactiver' : 'Désactiver'}
                        </Button>
                        <Button
                          variant="secondary"
                          onClick={() => onAction({ type: 'motdepasse', compte: c })}
                          aria-label={`Réinitialiser le mot de passe de ${c.email}`}
                        >
                          Réinitialiser le mot de passe
                        </Button>
                        {c.mfaActif && (
                          <Button
                            variant="secondary"
                            onClick={() => onAction({ type: 'mfa', compte: c })}
                            aria-label={`Réinitialiser la double authentification de ${c.email}`}
                          >
                            Réinitialiser la double authentification
                          </Button>
                        )}
                      </div>
                    )}
                  </td>
                </tr>
              )
            })}
          </tbody>
        </Table>
      )}
    </>
  )
}

interface DialogueProps {
  compte: UserResponse
  onClose: () => void
  onFait: (message: string) => void
}

function useEnvoi() {
  const [envoi, setEnvoi] = useState(false)
  const [erreur, setErreur] = useState<string | null>(null)
  async function executer(operation: () => Promise<void>) {
    setEnvoi(true)
    setErreur(null)
    try {
      await operation()
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : 'Opération impossible. Réessayez.')
    } finally {
      setEnvoi(false)
    }
  }
  return { envoi, erreur, executer, setErreur }
}

function ModifierCompte({ compte, onClose, onFait }: DialogueProps) {
  const [role, setRole] = useState<Role>(compte.role)
  const [ressort, setRessort] = useState<'' | Ressort>(compte.ressort ?? '')
  const { envoi, erreur, executer, setErreur } = useEnvoi()

  function enregistrer() {
    if (role === 'MAGISTRAT' && ressort === '') {
      setErreur('Choisissez le ressort du magistrat.')
      return
    }
    void executer(async () => {
      // Le rôle d'abord : le ressort ne s'attribue qu'à un magistrat.
      if (role !== compte.role) await changerRoleCompte(compte.id, role)
      if (role === 'MAGISTRAT' && ressort !== compte.ressort) await changerRessortCompte(compte.id, ressort as Ressort)
      onFait(`Compte ${compte.email} mis à jour.`)
    })
  }

  return (
    <Modal
      open
      onClose={onClose}
      title={`Modifier ${compte.email}`}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={envoi}>
            Annuler
          </Button>
          <Button onClick={enregistrer} disabled={envoi}>
            {envoi ? 'Enregistrement…' : 'Enregistrer'}
          </Button>
        </>
      }
    >
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <Field label="Nouveau rôle">
        <Select value={role} onChange={(e) => setRole(e.target.value as Role)}>
          {ROLES.map((r) => (
            <option key={r} value={r}>
              {ROLE_LABELS[r]}
            </option>
          ))}
        </Select>
      </Field>
      {role === 'MAGISTRAT' && (
        <Field label="Ressort du magistrat">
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
      <p className="dop-muted">Le changement s'applique à la prochaine connexion de l'utilisateur.</p>
    </Modal>
  )
}

function ConfirmerStatut({ compte, onClose, onFait }: DialogueProps) {
  const activer = compte.actif === false
  const { envoi, erreur, executer } = useEnvoi()
  return (
    <Modal
      open
      onClose={onClose}
      title={activer ? 'Réactiver le compte' : 'Désactiver le compte'}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={envoi}>
            Annuler
          </Button>
          <Button
            onClick={() =>
              void executer(async () => {
                await changerStatutCompte(compte.id, activer)
                onFait(`Compte ${compte.email} ${activer ? 'réactivé' : 'désactivé'}.`)
              })
            }
            disabled={envoi}
          >
            {activer ? 'Confirmer la réactivation' : 'Confirmer la désactivation'}
          </Button>
        </>
      }
    >
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <p>
        {activer
          ? `${compte.email} pourra de nouveau se connecter.`
          : `${compte.email} ne pourra plus se connecter. Ses données et l'historique sont conservés ; le compte peut être réactivé.`}
      </p>
    </Modal>
  )
}

function ConfirmerMfa({ compte, onClose, onFait }: DialogueProps) {
  const { envoi, erreur, executer } = useEnvoi()
  return (
    <Modal
      open
      onClose={onClose}
      title="Réinitialiser la double authentification"
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={envoi}>
            Annuler
          </Button>
          <Button
            onClick={() =>
              void executer(async () => {
                await reinitialiserMfaCompte(compte.id)
                onFait(`Double authentification de ${compte.email} réinitialisée.`)
              })
            }
            disabled={envoi}
          >
            Confirmer la réinitialisation
          </Button>
        </>
      }
    >
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <p>
        À utiliser si {compte.email} a perdu son appareil. Vérifiez son identité avant de confirmer : à sa prochaine
        connexion, il devra enregistrer un nouvel appareil.
      </p>
    </Modal>
  )
}

// S68 : nouveau mot de passe provisoire, affiché une fois dans la fenêtre, valable 72 heures.
function ReinitialiserMotDePasse({ compte, onClose, onFait }: DialogueProps) {
  const { envoi, erreur, executer } = useEnvoi()
  const [provisoire, setProvisoire] = useState<string | null>(null)
  const fermer = () => (provisoire ? onFait(`Mot de passe de ${compte.email} réinitialisé.`) : onClose())
  return (
    <Modal
      open
      onClose={fermer}
      title="Réinitialiser le mot de passe"
      footer={
        provisoire ? (
          <Button onClick={fermer}>J'ai transmis le mot de passe</Button>
        ) : (
          <>
            <Button variant="secondary" onClick={onClose} disabled={envoi}>
              Annuler
            </Button>
            <Button
              onClick={() =>
                void executer(async () => {
                  setProvisoire((await reinitialiserMotDePasseCompte(compte.id)).motDePasseProvisoire)
                })
              }
              disabled={envoi}
            >
              Générer un mot de passe provisoire
            </Button>
          </>
        )
      }
    >
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      {provisoire ? (
        <Alert tone="success" title={`Nouveau mot de passe provisoire pour ${compte.email}`}>
          <p>
            <code className="dop-secret">{provisoire}</code>
          </p>
          <p>
            Transmettez-le par un canal sûr. Il ne sera plus affiché et expire dans 72 heures ; l'utilisateur choisira
            son propre mot de passe à la connexion.
          </p>
        </Alert>
      ) : (
        <p>
          L'ancien mot de passe de {compte.email} cessera de fonctionner immédiatement. Vérifiez l'identité de la
          personne avant de confirmer. Sa double authentification est conservée.
        </p>
      )}
    </Modal>
  )
}

export default Comptes
