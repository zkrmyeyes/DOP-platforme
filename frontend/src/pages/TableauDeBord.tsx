import { tableauDeBord } from '../api/endpoints'
import type { LigneTableauDeBord, TableauDeBordResponse } from '../api/types'
import { useApi } from '../api/useApi'
import { Chargement } from '../components/Chargement'
import { Banner, Breadcrumb, Stat, StatGrid, Table } from '../design-system'

// S74 (FR-39) : tableau de bord de conformité, pour l'autorité de tutelle (toute la liste) et le magistrat (son
// ressort). Uniquement des nombres : aucune donnée nominative.
function TableauDeBord() {
  const tableau = useApi(tableauDeBord)
  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: 'Tableau de bord' }]} />
      <Banner
        title="Tableau de bord de conformité"
        subtitle={tableau.statut === 'ok' && tableau.donnees.libelleRessort ? tableau.donnees.libelleRessort : 'Ensemble des assujettis'}
      />
      <main className="ds-container dop-stack">
        <Chargement etat={tableau} recharger={tableau.recharger} libelle="Calcul du tableau de bord…">
          {(t) => <Contenu t={t} />}
        </Chargement>
      </main>
    </>
  )
}

function Contenu({ t }: { t: TableauDeBordResponse }) {
  const g = t.global
  return (
    <>
      <section aria-labelledby="titre-chiffres">
        <h2 id="titre-chiffres">Chiffres clés</h2>
        <StatGrid>
          <Stat value={`${g.tauxDepot} %`} label={`Taux de dépôt (${g.deposees} assujetti(s) sur ${g.assujettis} en règle)`} />
          <Stat value={String(g.declarations)} label="Déclarations déposées" />
          <Stat value={String(g.defaillants)} label="Défaillants (échéance dépassée sans dépôt)" />
          <Stat value={String(g.misesEnDemeure)} label="Mises en demeure" />
        </StatGrid>
      </section>

      <section aria-labelledby="titre-taux">
        <h2 id="titre-taux">Taux de dépôt par catégorie d'assujettis</h2>
        <ul className="dop-meters">
          {t.parCategorie.map((l) => (
            <Jauge key={l.categorie ?? l.libelle} ligne={l} />
          ))}
        </ul>
        <p className="dop-muted">
          Part des assujettis de chaque catégorie ayant déposé leur déclaration depuis leur entrée en fonction.
        </p>
      </section>

      <section aria-labelledby="titre-detail">
        <h2 id="titre-detail">Détail par catégorie</h2>
        <Table caption="Assujettis, dépôts, défaillants et mises en demeure par catégorie">
          <thead>
            <tr>
              <th scope="col">Catégorie</th>
              <th scope="col">Assujettis</th>
              <th scope="col">En règle</th>
              <th scope="col">En attente</th>
              <th scope="col">Défaillants</th>
              <th scope="col">Taux de dépôt</th>
              <th scope="col">Déclarations</th>
              <th scope="col">Mises en demeure</th>
            </tr>
          </thead>
          <tbody>
            {[...t.parCategorie, g].map((l) => (
              <tr key={l.categorie ?? 'ensemble'} className={l.categorie === null ? 'dop-ligne-total' : undefined}>
                <th scope="row">{l.libelle}</th>
                <td>{l.assujettis}</td>
                <td>{l.deposees}</td>
                <td>{l.enAttente}</td>
                <td>{l.defaillants}</td>
                <td>{l.assujettis === 0 ? '—' : `${l.tauxDepot} %`}</td>
                <td>{l.declarations}</td>
                <td>{l.misesEnDemeure}</td>
              </tr>
            ))}
          </tbody>
        </Table>
      </section>
    </>
  )
}

/** Une ligne de la liste de jauges : nom, barre (taux de dépôt) et chiffre. Une catégorie vide n'a pas de barre. */
function Jauge({ ligne: l }: { ligne: LigneTableauDeBord }) {
  const vide = l.assujettis === 0
  const detail = vide
    ? `${l.libelle} : aucun assujetti`
    : `${l.libelle} : ${l.tauxDepot} % (${l.deposees} sur ${l.assujettis}), ${l.defaillants} défaillant(s)`
  return (
    <li className="dop-meter" title={detail}>
      <span className="dop-meter__nom">{l.libelle}</span>
      {vide ? (
        <span className="dop-meter__vide">Aucun assujetti</span>
      ) : (
        <span
          className="dop-meter__piste"
          role="meter"
          aria-label={l.libelle}
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={l.tauxDepot}
          aria-valuetext={detail}
        >
          <span className="dop-meter__barre" style={{ inlineSize: `${l.tauxDepot}%` }} />
        </span>
      )}
      <span className="dop-meter__chiffre">
        {vide ? '—' : `${l.tauxDepot} %`}
        {!vide && <span className="dop-muted"> ({l.deposees}/{l.assujettis})</span>}
      </span>
    </li>
  )
}

export default TableauDeBord
