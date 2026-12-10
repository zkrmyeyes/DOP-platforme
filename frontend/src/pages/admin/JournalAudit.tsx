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
import { useT } from '../../i18n'

const TAILLE_PAGE = 50

// Journal d'audit (S48, S30) : qui a fait quoi, quand, d'où, avec quel résultat, et contrôle d'intégrité de la
// chaîne de hachages. Aucun contenu métier n'y figure (S65).
function JournalAudit() {
  const t = useT()
  const [filtre, setFiltre] = useState<FiltreJournal>({ page: 0, size: TAILLE_PAGE })
  const [saisie, setSaisie] = useState({ actor: '', action: '' })
  const evenements = useApi(() => journalAudit(filtre), [filtre])

  function rechercher(e: FormEvent) {
    e.preventDefault()
    setFiltre({ ...saisie, page: 0, size: TAILLE_PAGE })
  }

  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('journalAudit.journalDAudit') }]} />
      <Banner title={t('journalAudit.journalDAudit')} subtitle={t('journalAudit.tracabiliteDesAccesEtDesActions')} />
      <main className="ds-container dop-stack">
        <Integrite />
        <section aria-labelledby="titre-evenements">
          <h2 id="titre-evenements">{t('journalAudit.evenements')}</h2>
          <form className="dop-filters" onSubmit={rechercher} aria-label={t('journalAudit.filtrerLeJournal')}>
            <Field label={t('journalAudit.auteurAdresseEMail')}>
              <Input type="search" value={saisie.actor} onChange={(e) => setSaisie({ ...saisie, actor: e.target.value })} />
            </Field>
            <Field label={t('journalAudit.action')}>
              <Input
                type="search"
                value={saisie.action}
                onChange={(e) => setSaisie({ ...saisie, action: e.target.value })}
                placeholder={t('journalAudit.exLoginRoleChange')}
              />
            </Field>
            <div>
              <Button type="submit">{t('journalAudit.filtrer')}</Button>
            </div>
          </form>
          <Chargement etat={evenements} recharger={evenements.recharger} libelle={t('journalAudit.chargementDuJournal')}>
            {(liste) => (
              <>
                <TableEvenements liste={liste} />
                <nav className="dop-actions" aria-label={t('journalAudit.pagesDuJournal')}>
                  <Button
                    variant="secondary"
                    disabled={filtre.page === 0}
                    onClick={() => setFiltre({ ...filtre, page: filtre.page - 1 })}
                  >
                    {t('journalAudit.pagePrecedente')}
                  </Button>
                  <span>{t('journalAudit.page')} {filtre.page + 1}</span>
                  <Button
                    variant="secondary"
                    disabled={liste.length < filtre.size}
                    onClick={() => setFiltre({ ...filtre, page: filtre.page + 1 })}
                  >
                    {t('journalAudit.pageSuivante')}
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
  const t = useT()
  if (liste.length === 0) return <p>{t('journalAudit.aucunEvenementPourCesCriteres')}</p>
  return (
    <Table caption={t('journalAudit.evenementSDuPlusRecentAu', { nombre: liste.length })}>
      <thead>
        <tr>
          <th scope="col">{t('journalAudit.n')}</th>
          <th scope="col">{t('journalAudit.date')}</th>
          <th scope="col">{t('journalAudit.auteur')}</th>
          <th scope="col">{t('journalAudit.action')}</th>
          <th scope="col">{t('journalAudit.ressource')}</th>
          <th scope="col">{t('journalAudit.resultat')}</th>
          <th scope="col">{t('journalAudit.origine')}</th>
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
  const t = useT()
  const [resultat, setResultat] = useState<VerificationJournal | null>(null)
  const [erreur, setErreur] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  async function verifier() {
    setEnvoi(true)
    setErreur(null)
    try {
      setResultat(await verifierJournal())
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : t('journalAudit.verificationImpossibleReessayez'))
    } finally {
      setEnvoi(false)
    }
  }

  return (
    <section aria-labelledby="titre-integrite">
      <h2 id="titre-integrite">{t('journalAudit.integriteDuJournal')}</h2>
      <p>{t('journalAudit.chaqueEntreeContientLEmpreinteDe')}</p>
      <Button onClick={() => void verifier()} disabled={envoi}>
        {envoi ? t('journalAudit.verification') : t('journalAudit.verifierLIntegrite')}
      </Button>
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      {resultat &&
        (resultat.valid ? (
          <Alert tone="success" title={t('journalAudit.journalIntegre')}>
            <p>
              {t('journalAudit.entreeSVerifieeSEmpreinteDe', { checked: resultat.checked })}{' '}
              <code>{resultat.headHash ?? '—'}</code> {t('journalAudit.aConserverHorsDeLaPlateforme')}
            </p>
          </Alert>
        ) : (
          <Alert tone="danger" title={t('journalAudit.anomalieDetecteeDansLeJournal')}>
            <p>
              {t('journalAudit.premiereEntreeEnAnomalieN')} {resultat.firstBrokenSequence}. {resultat.reason} {t('journalAudit.entreeSValidesAvantElle', { checked: resultat.checked })}
            </p>
          </Alert>
        ))}
    </section>
  )
}

export default JournalAudit
