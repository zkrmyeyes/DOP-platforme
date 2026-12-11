import { useState } from 'react'
import { listerDossiers } from '../../api/endpoints'
import type { NiveauRisque, PageDossiers, StatutDossier, TriDossiers } from '../../api/types'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Banner, Breadcrumb, Button, Field, Select, StatusBadge, Table } from '../../design-system'
import { formatDate } from '../../format'
import { TYPE_LABELS } from '../declaration/libelles'
import { NIVEAU_RISQUE_LABELS, NIVEAU_RISQUE_TONES, STATUT_DOSSIER_LABELS, STATUT_DOSSIER_TONES } from './libelles'
import { useT } from '../../i18n'

const TAILLE = 20
const STATUTS = Object.keys(STATUT_DOSSIER_LABELS) as StatutDossier[]

// S46 : dossiers de suivi du ressort du magistrat (le serveur ne renvoie que ceux-là), filtrables par statut ;
// S32 : nombre d'écarts du rapprochement à examiner pour chacun ; S35 : score de risque de chacun, et tri des dossiers
// par score décroissant pour examiner d'abord les plus risqués (ceux qui n'ont pas encore de score à la fin).
function Dossiers() {
  const t = useT()
  const [statut, setStatut] = useState<StatutDossier | ''>('')
  const [tri, setTri] = useState<TriDossiers>('depot')
  const [page, setPage] = useState(0)
  const liste = useApi(() => listerDossiers({ statut: statut || undefined, tri, page, taille: TAILLE }), [statut, tri, page])
  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('dossiers.dossiersAExaminer') }]} />
      <Banner title={t('dossiers.dossiersDeMonRessort')} subtitle={t('dossiers.declarationsDeposeesAExaminerEtLeur')} />
      <main className="ds-container">
        <div className="dop-filters">
          <Field label={t('dossiers.statutDuDossier')}>
            <Select
              value={statut}
              onChange={(e) => {
                setStatut(e.target.value as StatutDossier | '')
                setPage(0)
              }}
            >
              <option value="">{t('dossiers.tousLesStatuts')}</option>
              {STATUTS.map((s) => (
                <option key={s} value={s}>
                  {t(STATUT_DOSSIER_LABELS[s])}
                </option>
              ))}
            </Select>
          </Field>
          <Field label={t('dossiers.trierPar')}>
            <Select
              value={tri}
              onChange={(e) => {
                setTri(e.target.value as TriDossiers)
                setPage(0)
              }}
            >
              <option value="depot">{t('dossiers.triParDepot')}</option>
              <option value="risque">{t('dossiers.triParRisque')}</option>
            </Select>
          </Field>
        </div>
        <Chargement etat={liste} recharger={liste.recharger} libelle={t('dossiers.chargementDesDossiers')}>
          {(resultat) => <ListeDossiers resultat={resultat} tri={tri} page={page} setPage={setPage} />}
        </Chargement>
      </main>
    </>
  )
}

function ListeDossiers({
  resultat,
  tri,
  page,
  setPage,
}: {
  resultat: PageDossiers
  tri: TriDossiers
  page: number
  setPage: (p: number) => void
}) {
  const t = useT()
  if (resultat.total === 0) return <p>{t('dossiers.aucunDossierPourCeFiltre')}</p>
  const pages = Math.max(1, Math.ceil(resultat.total / TAILLE))
  return (
    <>
      <Table caption={t('dossiers.dossierSPageSur', { total: resultat.total, valeur: page + 1, pages })}>
        <thead>
          <tr>
            <th scope="col">{t('dossiers.nDeDepot')}</th>
            <th scope="col">{t('dossiers.declarant')}</th>
            <th scope="col">{t('dossiers.type')}</th>
            <th scope="col" aria-sort={tri === 'depot' ? 'descending' : undefined}>
              {t('dossiers.deposeeLe')}
            </th>
            <th scope="col">{t('dossiers.statut')}</th>
            <th scope="col">{t('dossiers.ecartsAExaminer')}</th>
            <th scope="col" aria-sort={tri === 'risque' ? 'descending' : undefined}>
              {t('dossiers.risque')}
            </th>
            <th scope="col">
              <span className="ds-visually-hidden">{t('dossiers.action')}</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {resultat.dossiers.map((d) => (
            <tr key={d.id}>
              <td>{d.numeroDepot ?? '—'}</td>
              <td>{d.declarantEmail}</td>
              <td>
                {TYPE_LABELS[d.typeDeclaration] ? t(TYPE_LABELS[d.typeDeclaration]) : d.typeDeclaration}
                {d.anneeReference ? ` ${d.anneeReference}` : ''}
              </td>
              <td>{formatDate(d.soumiseLe ?? d.ouvertLe)}</td>
              <td>
                <StatusBadge tone={STATUT_DOSSIER_TONES[d.statut]}>{t(STATUT_DOSSIER_LABELS[d.statut])}</StatusBadge>
              </td>
              <td>
                <EcartsAExaminer nombre={d.ecartsAExaminer} />
              </td>
              <td>
                <ScoreRisque score={d.scoreRisque} niveau={d.niveauRisque} />
              </td>
              <td>
                <a href={`#/dossiers/${d.id}`}>{t('dossiers.ouvrir')}</a>
              </td>
            </tr>
          ))}
        </tbody>
      </Table>
      {pages > 1 && (
        <div className="ds-actions">
          <Button variant="secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>
            {t('dossiers.pagePrecedente')}
          </Button>
          <Button variant="secondary" disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>
            {t('dossiers.pageSuivante')}
          </Button>
        </div>
      )}
    </>
  )
}

/** S32 : écarts du rapprochement encore à qualifier (null : le rapprochement n'est pas encore arrivé). */
function EcartsAExaminer({ nombre }: { nombre: number | null | undefined }) {
  const t = useT()
  if (nombre == null) return <span className="dop-muted">{t('dossiers.rapprochementEnCours')}</span>
  if (nombre === 0) return <>{t('dossiers.aucunEcartAExaminer')}</>
  return <StatusBadge tone="warning">{t('dossiers.nombreAExaminer', { nombre })}</StatusBadge>
}

/** S35 : score de risque de la déclaration et son niveau (null : pas encore calculé, avec le rapprochement). */
function ScoreRisque({ score, niveau }: { score: number | null | undefined; niveau: NiveauRisque | null | undefined }) {
  const t = useT()
  if (score == null || niveau == null) return <span className="dop-muted">{t('dossiers.scoreNonCalcule')}</span>
  return <StatusBadge tone={NIVEAU_RISQUE_TONES[niveau]}>{t('dossiers.niveauEtScore', { niveau: t(NIVEAU_RISQUE_LABELS[niveau]), score })}</StatusBadge>
}

export default Dossiers
