import { tableauDeBord } from '../api/endpoints'
import type { LigneTableauDeBord, TableauDeBordResponse } from '../api/types'
import { useApi } from '../api/useApi'
import { Chargement } from '../components/Chargement'
import { Banner, Breadcrumb, Stat, StatGrid, Table } from '../design-system'
import { useT } from '../i18n'

// S74 (FR-39) : tableau de bord de conformité, pour l'autorité de tutelle (toute la liste) et le magistrat (son
// ressort). Uniquement des nombres : aucune donnée nominative.
function TableauDeBord() {
  const t = useT()
  const tableau = useApi(tableauDeBord)
  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('tableauDeBord.tableauDeBord') }]} />
      <Banner
        title={t('tableauDeBord.tableauDeBordDeConformite')}
        subtitle={tableau.statut === 'ok' && tableau.donnees.libelleRessort ? tableau.donnees.libelleRessort : t('tableauDeBord.ensembleDesAssujettis')}
      />
      <main className="ds-container dop-stack">
        <Chargement etat={tableau} recharger={tableau.recharger} libelle={t('tableauDeBord.calculDuTableauDeBord')}>
          {(donnees) => <Contenu tableau={donnees} />}
        </Chargement>
      </main>
    </>
  )
}

function Contenu({ tableau }: { tableau: TableauDeBordResponse }) {
  const t = useT()
  const g = tableau.global
  return (
    <>
      <section aria-labelledby="titre-chiffres">
        <h2 id="titre-chiffres">{t('tableauDeBord.chiffresCles')}</h2>
        <StatGrid>
          <Stat value={`${g.tauxDepot} %`} label={t('tableauDeBord.tauxDeDepotAssujettiSSur', { deposees: g.deposees, assujettis: g.assujettis })} />
          <Stat value={String(g.declarations)} label={t('tableauDeBord.declarationsDeposees')} />
          <Stat value={String(g.defaillants)} label={t('tableauDeBord.defaillantsEcheanceDepasseeSansDepot')} />
          <Stat value={String(g.misesEnDemeure)} label={t('tableauDeBord.misesEnDemeure')} />
        </StatGrid>
      </section>

      <section aria-labelledby="titre-taux">
        <h2 id="titre-taux">{t('tableauDeBord.tauxDeDepotParCategorieD')}</h2>
        <ul className="dop-meters">
          {tableau.parCategorie.map((l) => (
            <Jauge key={l.categorie ?? l.libelle} ligne={l} />
          ))}
        </ul>
        <p className="dop-muted">
          {t('tableauDeBord.partDesAssujettisDeChaqueCategorie')}
        </p>
      </section>

      <section aria-labelledby="titre-detail">
        <h2 id="titre-detail">{t('tableauDeBord.detailParCategorie')}</h2>
        <Table caption={t('tableauDeBord.assujettisDepotsDefaillantsEtMisesEn')}>
          <thead>
            <tr>
              <th scope="col">{t('tableauDeBord.categorie')}</th>
              <th scope="col">{t('tableauDeBord.assujettis')}</th>
              <th scope="col">{t('tableauDeBord.enRegle')}</th>
              <th scope="col">{t('tableauDeBord.enAttente')}</th>
              <th scope="col">{t('tableauDeBord.defaillants')}</th>
              <th scope="col">{t('tableauDeBord.tauxDeDepot')}</th>
              <th scope="col">{t('tableauDeBord.declarations')}</th>
              <th scope="col">{t('tableauDeBord.misesEnDemeure')}</th>
            </tr>
          </thead>
          <tbody>
            {[...tableau.parCategorie, g].map((l) => (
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
  const t = useT()
  const vide = l.assujettis === 0
  const detail = vide
    ? t('tableauDeBord.aucunAssujetti', { libelle: l.libelle })
    : t('tableauDeBord.surDefaillantS', { libelle: l.libelle, tauxDepot: l.tauxDepot, deposees: l.deposees, assujettis: l.assujettis, defaillants: l.defaillants })
  return (
    <li className="dop-meter" title={detail}>
      <span className="dop-meter__nom">{l.libelle}</span>
      {vide ? (
        <span className="dop-meter__vide">{t('tableauDeBord.aucunAssujetti2')}</span>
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
