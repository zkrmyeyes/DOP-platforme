import { useState } from 'react'
import { indicateurConformite, listerAssujettis } from '../api/endpoints'
import type { AssujettiResponse, Conformite, ConformiteResponse, StatutEcheance } from '../api/types'
import { useApi } from '../api/useApi'
import { Chargement } from '../components/Chargement'
import { Banner, Breadcrumb, Field, Input, Select, Stat, StatGrid, StatusBadge, Table } from '../design-system'
import { formatDate } from '../format'
import { CONFORMITE_LABELS, CONFORMITE_TONES, LISTE_LABELS, STATUT_LABELS, STATUT_TONES } from './libelles'
import { HistoriqueListes } from './tutelle/HistoriqueListes'
import { ImportListe } from './tutelle/ImportListe'

// Espace de l'autorité de tutelle (S43, S47) : indicateur de conformité, import CSV, validation des listes (S70),
// liste des assujettis avec leur échéance et leur situation.
function Assujettis() {
  const [version, setVersion] = useState(0)
  const recharger = () => setVersion((v) => v + 1)
  const assujettis = useApi(listerAssujettis, [version])
  const conformite = useApi(indicateurConformite, [version])
  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: 'Assujettis' }]} />
      <Banner title="Liste des assujettis" subtitle="Conformité, import des listes et suivi des échéances" />
      <main className="ds-container dop-stack">
        <section aria-labelledby="titre-conformite">
          <h2 id="titre-conformite">Conformité</h2>
          <Chargement etat={conformite} recharger={conformite.recharger} libelle="Calcul de l'indicateur…">
            {(c) => <Indicateur c={c} />}
          </Chargement>
        </section>

        <ImportListe onImporte={recharger} />

        <section aria-labelledby="titre-listes">
          <h2 id="titre-listes">Listes importées</h2>
          <HistoriqueListes version={version} onValidee={recharger} />
        </section>

        <section aria-labelledby="titre-assujettis">
          <h2 id="titre-assujettis">Assujettis</h2>
          <Chargement etat={assujettis} recharger={assujettis.recharger} libelle="Chargement des assujettis…">
            {(liste) => <ListeAssujettis liste={liste} />}
          </Chargement>
        </section>
      </main>
    </>
  )
}

function Indicateur({ c }: { c: ConformiteResponse }) {
  return (
    <StatGrid>
      <Stat value={`${c.tauxDepot} %`} label={`Taux de dépôt (${c.deposees} sur ${c.total})`} />
      <Stat value={String(c.deposees)} label="Déclarations déposées" />
      <Stat value={String(c.enAttente)} label="En attente, dans le délai" />
      <Stat value={String(c.enRetard)} label="En retard" />
    </StatGrid>
  )
}

function ListeAssujettis({ liste }: { liste: AssujettiResponse[] }) {
  const [search, setSearch] = useState('')
  const [statut, setStatut] = useState<'' | StatutEcheance>('')
  const [conformite, setConformite] = useState<'' | Conformite>('')

  const rows = liste.filter(
    (a) =>
      (statut === '' || a.statutEcheance === statut) &&
      (conformite === '' || a.conformite === conformite) &&
      `${a.nom} ${a.prenom} ${a.organisme} ${a.cin}`.toLowerCase().includes(search.trim().toLowerCase()),
  )
  return (
    <>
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
        <Field label="Situation">
          <Select value={conformite} onChange={(e) => setConformite(e.target.value as '' | Conformite)}>
            <option value="">Toutes</option>
            <option value="DEPOSEE">Déclaration déposée</option>
            <option value="EN_ATTENTE">En attente</option>
            <option value="EN_RETARD">En retard</option>
          </Select>
        </Field>
      </div>

      <Table caption={`${rows.length} assujetti(s) affiché(s)`}>
        <thead>
          <tr>
            <th scope="col">Nom</th>
            <th scope="col">Organisme</th>
            <th scope="col">Catégorie</th>
            <th scope="col">Date limite</th>
            <th scope="col">Jours restants</th>
            <th scope="col">Échéance</th>
            <th scope="col">Situation</th>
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
              <td>
                <StatusBadge tone={CONFORMITE_TONES[a.conformite]}>{CONFORMITE_LABELS[a.conformite]}</StatusBadge>
                {a.dernierNumeroDepot && (
                  <div className="dop-muted">
                    n° {a.dernierNumeroDepot}, le {formatDate(a.dernierDepotLe)}
                  </div>
                )}
              </td>
              <td>{LISTE_LABELS[a.statutListe]}</td>
            </tr>
          ))}
          {rows.length === 0 && (
            <tr>
              <td colSpan={8}>
                {liste.length === 0
                  ? 'Aucun assujetti pour le moment : importez une liste.'
                  : 'Aucun assujetti ne correspond à votre recherche. Modifiez le texte ou les filtres.'}
              </td>
            </tr>
          )}
        </tbody>
      </Table>
    </>
  )
}

export default Assujettis
