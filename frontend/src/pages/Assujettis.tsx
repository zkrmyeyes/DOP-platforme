import { useState } from 'react'
import { listerAssujettis } from '../api/endpoints'
import type { AssujettiResponse, StatutEcheance } from '../api/types'
import { useApi } from '../api/useApi'
import { Chargement } from '../components/Chargement'
import { Banner, Breadcrumb, Card, Field, Input, Select, StatusBadge, Table } from '../design-system'
import { formatDate } from '../format'
import { LISTE_LABELS, STATUT_LABELS, STATUT_TONES } from './libelles'

// Espace de l'autorité de tutelle (S43) : liste des assujettis et de leurs échéances (GET /assujettis).
function Assujettis() {
  const assujettis = useApi(listerAssujettis)
  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: 'Assujettis' }]} />
      <Banner title="Liste des assujettis" subtitle="Suivi des échéances de déclaration" />
      <main className="ds-container">
        <Chargement etat={assujettis} recharger={assujettis.recharger} libelle="Chargement des assujettis…">
          {(liste) => <ListeAssujettis liste={liste} />}
        </Chargement>
      </main>
    </>
  )
}

function ListeAssujettis({ liste }: { liste: AssujettiResponse[] }) {
  const [search, setSearch] = useState('')
  const [statut, setStatut] = useState<'' | StatutEcheance>('')

  const rows = liste.filter(
    (a) =>
      (statut === '' || a.statutEcheance === statut) &&
      `${a.nom} ${a.prenom} ${a.organisme} ${a.cin}`.toLowerCase().includes(search.trim().toLowerCase()),
  )
  const count = (s: StatutEcheance) => liste.filter((a) => a.statutEcheance === s).length

  return (
    <>
      <div className="dop-cards">
        <Card title={`${liste.length} assujetti(s)`}>
          <p style={{ margin: 0 }}>Sur les listes importées.</p>
        </Card>
        <Card title={`${count('PROCHE')} échéance(s) proche(s)`}>
          <p style={{ margin: 0 }}>À rappeler prochainement.</p>
        </Card>
        <Card title={`${count('DEPASSEE')} échéance(s) dépassée(s)`}>
          <p style={{ margin: 0 }}>À traiter en priorité.</p>
        </Card>
      </div>

      <h2>Assujettis</h2>
      <div className="dop-filters">
        <Field label="Rechercher">
          <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Nom, prénom, CIN ou organisme" />
        </Field>
        <Field label="Statut de l'échéance">
          <Select value={statut} onChange={(e) => setStatut(e.target.value as '' | StatutEcheance)}>
            <option value="">Tous</option>
            <option value="A_VENIR">À venir</option>
            <option value="PROCHE">Échéance proche</option>
            <option value="DEPASSEE">Échéance dépassée</option>
          </Select>
        </Field>
      </div>

      <Table caption={`${rows.length} assujetti(s) affiché(s)`}>
        <thead>
          <tr>
            <th scope="col">Nom</th>
            <th scope="col">Organisme</th>
            <th scope="col">Catégorie</th>
            <th scope="col">Échéance</th>
            <th scope="col">Jours restants</th>
            <th scope="col">Statut</th>
            <th scope="col">Liste</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((a) => (
            <tr key={a.id}>
              <td>
                {a.nom} {a.prenom}
              </td>
              <td>{a.organisme}</td>
              <td>{a.libelleCategorie}</td>
              <td>{formatDate(a.echeanceDeclaration)}</td>
              <td>{a.joursRestants}</td>
              <td>
                <StatusBadge tone={STATUT_TONES[a.statutEcheance]}>{STATUT_LABELS[a.statutEcheance]}</StatusBadge>
              </td>
              <td>{LISTE_LABELS[a.statutListe]}</td>
            </tr>
          ))}
          {rows.length === 0 && (
            <tr>
              <td colSpan={7}>
                {liste.length === 0
                  ? 'Aucun assujetti pour le moment : importez une liste.'
                  : 'Aucun assujetti ne correspond à votre recherche. Modifiez le texte ou le statut.'}
              </td>
            </tr>
          )}
        </tbody>
      </Table>
    </>
  )
}

export default Assujettis
