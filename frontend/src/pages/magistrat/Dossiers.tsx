import { useState } from 'react'
import { listerDossiers } from '../../api/endpoints'
import type { PageDossiers, StatutDossier } from '../../api/types'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Banner, Breadcrumb, Button, Field, Select, StatusBadge, Table } from '../../design-system'
import { formatDate } from '../../format'
import { TYPE_LABELS } from '../declaration/libelles'
import { STATUT_DOSSIER_LABELS, STATUT_DOSSIER_TONES } from './libelles'

const TAILLE = 20
const STATUTS = Object.keys(STATUT_DOSSIER_LABELS) as StatutDossier[]

// S46 : dossiers de suivi du ressort du magistrat (le serveur ne renvoie que ceux-là), filtrables par statut.
function Dossiers() {
  const [statut, setStatut] = useState<StatutDossier | ''>('')
  const [page, setPage] = useState(0)
  const liste = useApi(() => listerDossiers({ statut: statut || undefined, page, taille: TAILLE }), [statut, page])
  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: 'Dossiers à examiner' }]} />
      <Banner title="Dossiers de mon ressort" subtitle="Déclarations déposées à examiner et leur suivi" />
      <main className="ds-container">
        <div className="dop-filters">
          <Field label="Statut du dossier">
            <Select
              value={statut}
              onChange={(e) => {
                setStatut(e.target.value as StatutDossier | '')
                setPage(0)
              }}
            >
              <option value="">Tous les statuts</option>
              {STATUTS.map((s) => (
                <option key={s} value={s}>
                  {STATUT_DOSSIER_LABELS[s]}
                </option>
              ))}
            </Select>
          </Field>
        </div>
        <Chargement etat={liste} recharger={liste.recharger} libelle="Chargement des dossiers…">
          {(resultat) => <ListeDossiers resultat={resultat} page={page} setPage={setPage} />}
        </Chargement>
      </main>
    </>
  )
}

function ListeDossiers({ resultat, page, setPage }: { resultat: PageDossiers; page: number; setPage: (p: number) => void }) {
  if (resultat.total === 0) return <p>Aucun dossier pour ce filtre.</p>
  const pages = Math.max(1, Math.ceil(resultat.total / TAILLE))
  return (
    <>
      <Table caption={`${resultat.total} dossier(s), page ${page + 1} sur ${pages}`}>
        <thead>
          <tr>
            <th scope="col">N° de dépôt</th>
            <th scope="col">Déclarant</th>
            <th scope="col">Type</th>
            <th scope="col">Déposée le</th>
            <th scope="col">Statut</th>
            <th scope="col">
              <span className="ds-visually-hidden">Action</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {resultat.dossiers.map((d) => (
            <tr key={d.id}>
              <td>{d.numeroDepot ?? '—'}</td>
              <td>{d.declarantEmail}</td>
              <td>
                {TYPE_LABELS[d.typeDeclaration] ?? d.typeDeclaration}
                {d.anneeReference ? ` ${d.anneeReference}` : ''}
              </td>
              <td>{formatDate(d.soumiseLe ?? d.ouvertLe)}</td>
              <td>
                <StatusBadge tone={STATUT_DOSSIER_TONES[d.statut]}>{STATUT_DOSSIER_LABELS[d.statut]}</StatusBadge>
              </td>
              <td>
                <a href={`#/dossiers/${d.id}`}>Ouvrir</a>
              </td>
            </tr>
          ))}
        </tbody>
      </Table>
      {pages > 1 && (
        <div className="ds-actions">
          <Button variant="secondary" disabled={page === 0} onClick={() => setPage(page - 1)}>
            Page précédente
          </Button>
          <Button variant="secondary" disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>
            Page suivante
          </Button>
        </div>
      )}
    </>
  )
}

export default Dossiers
