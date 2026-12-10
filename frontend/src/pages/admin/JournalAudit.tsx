import { useState } from 'react'
import type { FormEvent } from 'react'
import { journalAudit, verifierJournal } from '../../api/endpoints'
import type { FiltreJournal } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { AuditEventResponse, VerificationJournal } from '../../api/types'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Alert, Banner, Breadcrumb, Button, Field, Input, StatusBadge, Table } from '../../design-system'
import { formatDateHeure } from '../../format'

const TAILLE_PAGE = 50

// Journal d'audit (S48, S30) : qui a fait quoi, quand, d'où, avec quel résultat, et contrôle d'intégrité de la
// chaîne de hachages. Aucun contenu métier n'y figure (S65).
function JournalAudit() {
  const [filtre, setFiltre] = useState<FiltreJournal>({ page: 0, size: TAILLE_PAGE })
  const [saisie, setSaisie] = useState({ actor: '', action: '' })
  const evenements = useApi(() => journalAudit(filtre), [filtre])

  function rechercher(e: FormEvent) {
    e.preventDefault()
    setFiltre({ ...saisie, page: 0, size: TAILLE_PAGE })
  }

  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: "Journal d'audit" }]} />
      <Banner title="Journal d'audit" subtitle="Traçabilité des accès et des actions, protégée par chaînage" />
      <main className="ds-container dop-stack">
        <Integrite />
        <section aria-labelledby="titre-evenements">
          <h2 id="titre-evenements">Événements</h2>
          <form className="dop-filters" onSubmit={rechercher} aria-label="Filtrer le journal">
            <Field label="Auteur (adresse e-mail)">
              <Input type="search" value={saisie.actor} onChange={(e) => setSaisie({ ...saisie, actor: e.target.value })} />
            </Field>
            <Field label="Action">
              <Input
                type="search"
                value={saisie.action}
                onChange={(e) => setSaisie({ ...saisie, action: e.target.value })}
                placeholder="ex. LOGIN, ROLE_CHANGE"
              />
            </Field>
            <div>
              <Button type="submit">Filtrer</Button>
            </div>
          </form>
          <Chargement etat={evenements} recharger={evenements.recharger} libelle="Chargement du journal…">
            {(liste) => (
              <>
                <TableEvenements liste={liste} />
                <nav className="dop-actions" aria-label="Pages du journal">
                  <Button
                    variant="secondary"
                    disabled={filtre.page === 0}
                    onClick={() => setFiltre({ ...filtre, page: filtre.page - 1 })}
                  >
                    Page précédente
                  </Button>
                  <span>Page {filtre.page + 1}</span>
                  <Button
                    variant="secondary"
                    disabled={liste.length < filtre.size}
                    onClick={() => setFiltre({ ...filtre, page: filtre.page + 1 })}
                  >
                    Page suivante
                  </Button>
                </nav>
              </>
            )}
          </Chargement>
        </section>
      </main>
    </>
  )
}

function TableEvenements({ liste }: { liste: AuditEventResponse[] }) {
  if (liste.length === 0) return <p>Aucun événement pour ces critères.</p>
  return (
    <Table caption={`${liste.length} événement(s), du plus récent au plus ancien`}>
      <thead>
        <tr>
          <th scope="col">N°</th>
          <th scope="col">Date</th>
          <th scope="col">Auteur</th>
          <th scope="col">Action</th>
          <th scope="col">Ressource</th>
          <th scope="col">Résultat</th>
          <th scope="col">Origine</th>
        </tr>
      </thead>
      <tbody>
        {liste.map((e) => (
          <tr key={e.sequence}>
            <td>{e.sequence}</td>
            <td>{formatDateHeure(e.occurredAt)}</td>
            <td>
              {e.actor}
              {e.actorRole && <div className="dop-muted">{e.actorRole}</div>}
            </td>
            <td>
              {e.action}
              {e.details && <div className="dop-muted">{e.details}</div>}
            </td>
            <td>{e.resource ?? '—'}</td>
            <td>{e.outcome ? <StatusBadge tone={tonResultat(e.outcome)}>{e.outcome}</StatusBadge> : '—'}</td>
            <td>
              {e.sourceIp ?? '—'}
              {e.service && <div className="dop-muted">{e.service}</div>}
            </td>
          </tr>
        ))}
      </tbody>
    </Table>
  )
}

function tonResultat(outcome: string) {
  const o = outcome.toUpperCase()
  if (o.startsWith('SUCC') || o === 'OK') return 'success' as const
  if (o.startsWith('FAIL') || o.startsWith('DEN') || o.startsWith('ECHEC') || o === 'KO') return 'danger' as const
  return 'neutral' as const
}

// Recalcul de la chaîne : signale la première entrée modifiée ou supprimée.
function Integrite() {
  const [resultat, setResultat] = useState<VerificationJournal | null>(null)
  const [erreur, setErreur] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  async function verifier() {
    setEnvoi(true)
    setErreur(null)
    try {
      setResultat(await verifierJournal())
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : 'Vérification impossible. Réessayez.')
    } finally {
      setEnvoi(false)
    }
  }

  return (
    <section aria-labelledby="titre-integrite">
      <h2 id="titre-integrite">Intégrité du journal</h2>
      <p>Chaque entrée contient l'empreinte de la précédente : toute modification ou suppression casse la chaîne.</p>
      <Button onClick={() => void verifier()} disabled={envoi}>
        {envoi ? 'Vérification…' : "Vérifier l'intégrité"}
      </Button>
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      {resultat &&
        (resultat.valid ? (
          <Alert tone="success" title="Journal intègre">
            <p>
              {resultat.checked} entrée(s) vérifiée(s). Empreinte de la dernière entrée :{' '}
              <code>{resultat.headHash ?? '—'}</code> (à conserver hors de la plateforme pour détecter aussi une
              suppression des dernières entrées).
            </p>
          </Alert>
        ) : (
          <Alert tone="danger" title="Anomalie détectée dans le journal">
            <p>
              Première entrée en anomalie : n° {resultat.firstBrokenSequence}. {resultat.reason} ({resultat.checked}{' '}
              entrée(s) valides avant elle.)
            </p>
          </Alert>
        ))}
    </section>
  )
}

export default JournalAudit
