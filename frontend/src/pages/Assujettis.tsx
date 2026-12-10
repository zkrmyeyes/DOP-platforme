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
import { useT } from '../i18n'

// Espace de l'autorité de tutelle (S43, S47) : indicateur de conformité, import CSV, validation des listes (S70),
// liste des assujettis avec leur échéance et leur situation.
function Assujettis() {
  const t = useT()
  const [version, setVersion] = useState(0)
  const recharger = () => setVersion((v) => v + 1)
  const assujettis = useApi(listerAssujettis, [version])
  const conformite = useApi(indicateurConformite, [version])
  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('assujettis.assujettis') }]} />
      <Banner title={t('assujettis.listeDesAssujettis')} subtitle={t('assujettis.conformiteImportDesListesEtSuivi')} />
      <main className="ds-container dop-stack">
        <section aria-labelledby="titre-conformite">
          <h2 id="titre-conformite">{t('assujettis.conformite')}</h2>
          <Chargement etat={conformite} recharger={conformite.recharger} libelle={t('assujettis.calculDeLIndicateur')}>
            {(c) => <Indicateur c={c} />}
          </Chargement>
        </section>

        <ImportListe onImporte={recharger} />

        <section aria-labelledby="titre-listes">
          <h2 id="titre-listes">{t('assujettis.listesImportees')}</h2>
          <HistoriqueListes version={version} onValidee={recharger} />
        </section>

        <section aria-labelledby="titre-assujettis">
          <h2 id="titre-assujettis">{t('assujettis.assujettis')}</h2>
          <Chargement etat={assujettis} recharger={assujettis.recharger} libelle={t('assujettis.chargementDesAssujettis')}>
            {(liste) => <ListeAssujettis liste={liste} />}
          </Chargement>
        </section>
      </main>
    </>
  )
}

function Indicateur({ c }: { c: ConformiteResponse }) {
  const t = useT()
  return (
    <StatGrid>
      <Stat value={`${c.tauxDepot} %`} label={t('assujettis.tauxDeDepotSur', { deposees: c.deposees, total: c.total })} />
      <Stat value={String(c.deposees)} label={t('assujettis.declarationsDeposees')} />
      <Stat value={String(c.enAttente)} label={t('assujettis.enAttenteDansLeDelai')} />
      <Stat value={String(c.enRetard)} label={t('assujettis.enRetard')} />
    </StatGrid>
  )
}

function ListeAssujettis({ liste }: { liste: AssujettiResponse[] }) {
  const t = useT()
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
        <Field label={t('assujettis.rechercher')}>
          <Input type="search" value={search} onChange={(e) => setSearch(e.target.value)} placeholder={t('assujettis.nomPrenomCinOuOrganisme')} />
        </Field>
        <Field label={t('assujettis.statutDeLEcheance')}>
          <Select value={statut} onChange={(e) => setStatut(e.target.value as '' | StatutEcheance)}>
            <option value="">{t('assujettis.tous')}</option>
            <option value="A_VENIR">{t('assujettis.aVenir')}</option>
            <option value="PROCHE">{t('assujettis.echeanceProche')}</option>
            <option value="DEPASSEE">{t('assujettis.echeanceDepassee')}</option>
          </Select>
        </Field>
        <Field label={t('assujettis.situation')}>
          <Select value={conformite} onChange={(e) => setConformite(e.target.value as '' | Conformite)}>
            <option value="">{t('assujettis.toutes')}</option>
            <option value="DEPOSEE">{t('assujettis.declarationDeposee')}</option>
            <option value="EN_ATTENTE">{t('assujettis.enAttente')}</option>
            <option value="EN_RETARD">{t('assujettis.enRetard')}</option>
          </Select>
        </Field>
      </div>

      <Table caption={t('assujettis.assujettiSAfficheS', { nombre: rows.length })}>
        <thead>
          <tr>
            <th scope="col">{t('assujettis.nom')}</th>
            <th scope="col">{t('assujettis.organisme')}</th>
            <th scope="col">{t('assujettis.categorie')}</th>
            <th scope="col">{t('assujettis.dateLimite')}</th>
            <th scope="col">{t('assujettis.joursRestants')}</th>
            <th scope="col">{t('assujettis.echeance')}</th>
            <th scope="col">{t('assujettis.situation')}</th>
            <th scope="col">{t('assujettis.liste')}</th>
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
                <StatusBadge tone={STATUT_TONES[a.statutEcheance]}>{t(STATUT_LABELS[a.statutEcheance])}</StatusBadge>
              </td>
              <td>
                <StatusBadge tone={CONFORMITE_TONES[a.conformite]}>{t(CONFORMITE_LABELS[a.conformite])}</StatusBadge>
                {a.dernierNumeroDepot && (
                  <div className="dop-muted">
                    {t('assujettis.nLe', { dernierNumeroDepot: a.dernierNumeroDepot, dernierDepotLe: formatDate(a.dernierDepotLe) })}
                  </div>
                )}
              </td>
              <td>{t(LISTE_LABELS[a.statutListe])}</td>
            </tr>
          ))}
          {rows.length === 0 && (
            <tr>
              <td colSpan={8}>
                {liste.length === 0
                  ? t('assujettis.aucunAssujettiPourLeMomentImportez')
                  : t('assujettis.aucunAssujettiNeCorrespondAVotre')}
              </td>
            </tr>
          )}
        </tbody>
      </Table>
    </>
  )
}

export default Assujettis
