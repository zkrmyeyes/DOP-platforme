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
import { useT } from '../../i18n'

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
  const t = useT()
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
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('comptes.comptes') }]} />
      <Banner title={t('comptes.gestionDesComptes')} subtitle={t('comptes.creationDesComptesRolesRessortsEt')} />
      <main className="ds-container dop-stack">
        <CreationCompte onCree={recharger} />
        <section aria-labelledby="titre-comptes">
          <h2 id="titre-comptes">{t('comptes.comptes')}</h2>
          {message && <Alert tone="success">{message}</Alert>}
          <Chargement etat={comptes} recharger={comptes.recharger} libelle={t('comptes.chargementDesComptes')}>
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
  const t = useT()
  const [search, setSearch] = useState('')
  const [role, setRole] = useState<'' | Role>('')
  const rows = liste.filter(
    (c) => (role === '' || c.role === role) && c.email.toLowerCase().includes(search.trim().toLowerCase()),
  )
  return (
    <>
      <div className="dop-filters">
        <Field label={t('comptes.rechercherUnCompte')}>
          <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} placeholder={t('comptes.adresseEMail')} />
        </Field>
        <Field label={t('comptes.filtrerParRole')}>
          <Select value={role} onChange={(e) => setRole(e.target.value as '' | Role)}>
            <option value="">{t('comptes.tous')}</option>
            {ROLES.map((r) => (
              <option key={r} value={r}>
                {t(ROLE_LABELS[r])}
              </option>
            ))}
          </Select>
        </Field>
      </div>
      {rows.length === 0 ? (
        <p>{t('comptes.aucunCompteNeCorrespondACes')}</p>
      ) : (
        <Table caption={t('comptes.compteS', { nombre: rows.length })}>
          <thead>
            <tr>
              <th scope="col">{t('comptes.adresseEMail')}</th>
              <th scope="col">{t('comptes.role')}</th>
              <th scope="col">{t('comptes.etat')}</th>
              <th scope="col">
                <span className="ds-visually-hidden">{t('comptes.actions')}</span>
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
                    {soiMeme && <div className="dop-muted">{t('comptes.votreCompte')}</div>}
                  </td>
                  <td>
                    {t(ROLE_LABELS[c.role])}
                    {c.ressort && <div className="dop-muted">{t(RESSORT_LABELS[c.ressort])}</div>}
                  </td>
                  <td>
                    <div className="dop-actions">
                      {c.actif === false ? (
                        <StatusBadge tone="danger">{t('comptes.desactive')}</StatusBadge>
                      ) : (
                        <StatusBadge tone="success">{t('comptes.actif')}</StatusBadge>
                      )}
                      {c.motDePasseProvisoire && <StatusBadge tone="warning">{t('comptes.motDePasseProvisoire')}</StatusBadge>}
                      {c.mfaActif ? (
                        <StatusBadge tone="info">{t('comptes.doubleAuthentification')}</StatusBadge>
                      ) : (
                        ROLES_MFA_OBLIGATOIRE.includes(c.role) && (
                          <StatusBadge tone="warning">{t('comptes.doubleAuthentificationAActiver')}</StatusBadge>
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
                          aria-label={t('comptes.modifier2', { email: c.email })}
                        >
                          {t('comptes.modifier')}
                        </Button>
                        <Button
                          variant="secondary"
                          onClick={() => onAction({ type: 'statut', compte: c })}
                          aria-label={c.actif === false ? t('comptes.reactiverEmail', { email: c.email }) : t('comptes.desactiverEmail', { email: c.email })}
                        >
                          {c.actif === false ? t('comptes.reactiver') : t('comptes.desactiver')}
                        </Button>
                        <Button
                          variant="secondary"
                          onClick={() => onAction({ type: 'motdepasse', compte: c })}
                          aria-label={t('comptes.reinitialiserLeMotDePasseDe', { email: c.email })}
                        >
                          {t('comptes.reinitialiserLeMotDePasse')}
                        </Button>
                        {c.mfaActif && (
                          <Button
                            variant="secondary"
                            onClick={() => onAction({ type: 'mfa', compte: c })}
                            aria-label={t('comptes.reinitialiserLaDoubleAuthentificationDe', { email: c.email })}
                          >
                            {t('comptes.reinitialiserLaDoubleAuthentification')}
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
  const t = useT()
  const [envoi, setEnvoi] = useState(false)
  const [erreur, setErreur] = useState<string | null>(null)
  async function executer(operation: () => Promise<void>) {
    setEnvoi(true)
    setErreur(null)
    try {
      await operation()
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : t('comptes.operationImpossible'))
    } finally {
      setEnvoi(false)
    }
  }
  return { envoi, erreur, executer, setErreur }
}

function ModifierCompte({ compte, onClose, onFait }: DialogueProps) {
  const t = useT()
  const [role, setRole] = useState<Role>(compte.role)
  const [ressort, setRessort] = useState<'' | Ressort>(compte.ressort ?? '')
  const { envoi, erreur, executer, setErreur } = useEnvoi()

  function enregistrer() {
    if (role === 'MAGISTRAT' && ressort === '') {
      setErreur(t('comptes.choisissezLeRessortDuMagistrat'))
      return
    }
    void executer(async () => {
      // Le rôle d'abord : le ressort ne s'attribue qu'à un magistrat.
      if (role !== compte.role) await changerRoleCompte(compte.id, role)
      if (role === 'MAGISTRAT' && ressort !== compte.ressort) await changerRessortCompte(compte.id, ressort as Ressort)
      onFait(t('comptes.compteMisAJour', { email: compte.email }))
    })
  }

  return (
    <Modal
      open
      onClose={onClose}
      title={t('comptes.modifier2', { email: compte.email })}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={envoi}>
            {t('comptes.annuler')}
          </Button>
          <Button onClick={enregistrer} disabled={envoi}>
            {envoi ? t('comptes.enregistrement') : t('comptes.enregistrer')}
          </Button>
        </>
      }
    >
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <Field label={t('comptes.nouveauRole')}>
        <Select value={role} onChange={(e) => setRole(e.target.value as Role)}>
          {ROLES.map((r) => (
            <option key={r} value={r}>
              {t(ROLE_LABELS[r])}
            </option>
          ))}
        </Select>
      </Field>
      {role === 'MAGISTRAT' && (
        <Field label={t('comptes.ressortDuMagistrat')}>
          <Select value={ressort} onChange={(e) => setRessort(e.target.value as '' | Ressort)}>
            <option value="">{t('comptes.choisir')}</option>
            {RESSORTS.map((r) => (
              <option key={r} value={r}>
                {t(RESSORT_LABELS[r])}
              </option>
            ))}
          </Select>
        </Field>
      )}
      <p className="dop-muted">{t('comptes.leChangementSAppliqueALa')}</p>
    </Modal>
  )
}

function ConfirmerStatut({ compte, onClose, onFait }: DialogueProps) {
  const t = useT()
  const activer = compte.actif === false
  const { envoi, erreur, executer } = useEnvoi()
  return (
    <Modal
      open
      onClose={onClose}
      title={activer ? t('comptes.reactiverLeCompte') : t('comptes.desactiverLeCompte')}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={envoi}>
            {t('comptes.annuler')}
          </Button>
          <Button
            onClick={() =>
              void executer(async () => {
                await changerStatutCompte(compte.id, activer)
                onFait(activer ? t('comptes.compteReactive', { email: compte.email }) : t('comptes.compteDesactive', { email: compte.email }))
              })
            }
            disabled={envoi}
          >
            {activer ? t('comptes.confirmerLaReactivation') : t('comptes.confirmerLaDesactivation')}
          </Button>
        </>
      }
    >
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <p>
        {activer
          ? t('comptes.pourraDeNouveauSeConnecter', { email: compte.email })
          : t('comptes.nePourraPlusSeConnecterSes', { email: compte.email })}
      </p>
    </Modal>
  )
}

function ConfirmerMfa({ compte, onClose, onFait }: DialogueProps) {
  const t = useT()
  const { envoi, erreur, executer } = useEnvoi()
  return (
    <Modal
      open
      onClose={onClose}
      title={t('comptes.reinitialiserLaDoubleAuthentification')}
      footer={
        <>
          <Button variant="secondary" onClick={onClose} disabled={envoi}>
            {t('comptes.annuler')}
          </Button>
          <Button
            onClick={() =>
              void executer(async () => {
                await reinitialiserMfaCompte(compte.id)
                onFait(t('comptes.doubleAuthentificationDeReinitialisee', { email: compte.email }))
              })
            }
            disabled={envoi}
          >
            {t('comptes.confirmerLaReinitialisation')}
          </Button>
        </>
      }
    >
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <p>
        {t('comptes.aUtiliserSiAPerduSon', { email: compte.email })}
      </p>
    </Modal>
  )
}

// S68 : nouveau mot de passe provisoire, affiché une fois dans la fenêtre, valable 72 heures.
function ReinitialiserMotDePasse({ compte, onClose, onFait }: DialogueProps) {
  const t = useT()
  const { envoi, erreur, executer } = useEnvoi()
  const [provisoire, setProvisoire] = useState<string | null>(null)
  const fermer = () => (provisoire ? onFait(t('comptes.motDePasseDeReinitialise', { email: compte.email })) : onClose())
  return (
    <Modal
      open
      onClose={fermer}
      title={t('comptes.reinitialiserLeMotDePasse')}
      footer={
        provisoire ? (
          <Button onClick={fermer}>{t('comptes.jAiTransmisLeMotDe')}</Button>
        ) : (
          <>
            <Button variant="secondary" onClick={onClose} disabled={envoi}>
              {t('comptes.annuler')}
            </Button>
            <Button
              onClick={() =>
                void executer(async () => {
                  setProvisoire((await reinitialiserMotDePasseCompte(compte.id)).motDePasseProvisoire)
                })
              }
              disabled={envoi}
            >
              {t('comptes.genererUnMotDePasseProvisoire')}
            </Button>
          </>
        )
      }
    >
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      {provisoire ? (
        <Alert tone="success" title={t('comptes.nouveauMotDePasseProvisoirePour', { email: compte.email })}>
          <p>
            <code className="dop-secret">{provisoire}</code>
          </p>
          <p>
            {t('comptes.transmettezLeParUnCanalSur')}
          </p>
        </Alert>
      ) : (
        <p>
          {t('comptes.lAncienMotDePasseDe', { email: compte.email })}
        </p>
      )}
    </Modal>
  )
}

export default Comptes
