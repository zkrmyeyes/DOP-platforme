import { useState } from 'react'
import type { ReactNode } from 'react'
import { useParams } from 'react-router'
import {
  cloturerDossier,
  emettreObservation,
  historiqueDossier,
  lireDeclarationEnExamen,
  lireDossier,
  listerPiecesEnExamen,
  ouvrirExamen,
  telechargerPieceEnExamen,
  transmettreAuParquet,
} from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { DeclarationExamen, DossierResponse, ObservationDossier } from '../../api/types'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Alert, Banner, Breadcrumb, Button, Card, StatusBadge, Table } from '../../design-system'
import { formatDate, formatDateHeure } from '../../format'
import { enregistrerFichier, montant, tailleLisible } from '../../utils/fichiers'
import { TYPE_LABELS } from '../declaration/libelles'
import { SECTION_FAMILLE, SECTION_IMMOBILIERS, SECTION_MOBILIERS, SECTION_REVENUS } from '../declaration/sections'
import type { ConfigSection } from '../declaration/SectionElements'
import { STATUT_DOSSIER_LABELS, STATUT_DOSSIER_TONES } from './libelles'
import { Rapprochement } from './Rapprochement'
import { TexteAction } from './TexteAction'
import { riche, useT } from '../../i18n'

const TEXTE_MAX = 4000
const MOTIF_MAX = 1000

// S46 : vue détaillée d'un dossier du ressort (déclaration, pièces, observations, historique) et actions du
// magistrat selon le statut. Le serveur reste juge de chaque transition (S26 à S30, S72).
// S31 à S33 : rapprochement avec les administrations, écarts et leur qualification (voir Rapprochement.tsx).
function DossierDetail() {
  const t = useT()
  const id = Number(useParams().id)
  const chargement = useApi(() => lireDossier(id), [id])
  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('dossierDetail.dossiers'), href: '#/dossiers' }, { label: t('dossierDetail.dossier') }]} />
      <Chargement etat={chargement} recharger={chargement.recharger} libelle={t('dossierDetail.chargementDuDossier')}>
        {(dossier) => <Dossier initial={dossier} />}
      </Chargement>
    </>
  )
}

function Dossier({ initial }: { initial: DossierResponse }) {
  const t = useT()
  const [dossier, setDossier] = useState(initial)
  const [versionHistorique, setVersionHistorique] = useState(0)
  const mettreAJour = (d: DossierResponse) => {
    setDossier(d)
    setVersionHistorique((v) => v + 1)
  }
  return (
    <>
      <Banner
        title={t('dossierDetail.dossier2', { valeur: dossier.numeroDepot ?? t('dossierDetail.numeroInterne', { id: dossier.id }) })}
        subtitle={`${TYPE_LABELS[dossier.typeDeclaration] ? t(TYPE_LABELS[dossier.typeDeclaration]) : dossier.typeDeclaration}${dossier.anneeReference ? ` ${dossier.anneeReference}` : ''} · ${dossier.declarantEmail}`}
      />
      <main className="ds-container dop-stack">
        <Card>
          <dl className="dop-dl">
            <dt>{t('dossierDetail.statut')}</dt>
            <dd>
              <StatusBadge tone={STATUT_DOSSIER_TONES[dossier.statut]}>{t(STATUT_DOSSIER_LABELS[dossier.statut])}</StatusBadge>
            </dd>
            <dt>{t('dossierDetail.ressort')}</dt>
            <dd>{dossier.libelleRessort}</dd>
            <dt>{t('dossierDetail.deposeeLe')}</dt>
            <dd>{formatDateHeure(dossier.soumiseLe)}</dd>
            {dossier.categorieAssujetti && (
              <>
                <dt>{t('dossierDetail.categorie')}</dt>
                <dd>{dossier.categorieAssujetti}</dd>
              </>
            )}
            {dossier.examinateur && (
              <>
                <dt>{t('dossierDetail.examenOuvertPar')}</dt>
                <dd>
                  {t('dossierDetail.le', { examinateur: dossier.examinateur, examenDebuteLe: formatDate(dossier.examenDebuteLe) })}
                </dd>
              </>
            )}
          </dl>
        </Card>

        <Actions dossier={dossier} onFait={mettreAJour} />

        <h2>{t('rapprochement.titre')}</h2>
        <Rapprochement dossierId={dossier.id} statut={dossier.statut} onQualifie={() => setVersionHistorique((v) => v + 1)} />

        <h2>{t('dossierDetail.observations')}</h2>
        <Observations observations={dossier.observations} />

        <h2>{t('dossierDetail.declaration')}</h2>
        <Declaration declarationId={dossier.declarationId} />

        <h2>{t('dossierDetail.piecesJustificatives')}</h2>
        <Pieces declarationId={dossier.declarationId} />

        <h2>{t('dossierDetail.historique')}</h2>
        <Historique id={dossier.id} version={versionHistorique} />
      </main>
    </>
  )
}

function Actions({ dossier, onFait }: { dossier: DossierResponse; onFait: (d: DossierResponse) => void }) {
  const t = useT()
  const [erreur, setErreur] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  async function commencer() {
    setEnvoi(true)
    setErreur(null)
    try {
      onFait(await ouvrirExamen(dossier.id))
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : t('dossierDetail.ouvertureDeLExamenImpossibleReessayez'))
    } finally {
      setEnvoi(false)
    }
  }

  switch (dossier.statut) {
    case 'OUVERT':
      return (
        <Card>
          <p style={{ marginTop: 0 }}>{t('dossierDetail.ceDossierNEstPasEncore')}</p>
          {erreur && <Alert tone="danger">{erreur}</Alert>}
          <Button onClick={() => void commencer()} disabled={envoi}>
            {envoi ? t('dossierDetail.ouverture') : t('dossierDetail.ouvrirLExamen')}
          </Button>
        </Card>
      )
    case 'EN_EXAMEN':
    case 'REPONSE_RECUE':
      return (
        <Card>
          <TexteAction
            titre={t('dossierDetail.emettreUneObservation')}
            libelle={t('dossierDetail.observationAdresseeAuDeclarant')}
            aide={t('dossierDetail.leDeclarantEstPrevenuEtDispose', { TEXTE_MAX })}
            max={TEXTE_MAX}
            bouton={t('dossierDetail.envoyerLObservation')}
            executer={(texte) => emettreObservation(dossier.id, texte)}
            onFait={onFait}
          />
          <TexteAction
            titre={t('dossierDetail.cloturerLeDossier')}
            libelle={t('dossierDetail.conclusionDeLExamen')}
            aide={t('dossierDetail.apresLaClotureLeDossierNe', { MOTIF_MAX })}
            max={MOTIF_MAX}
            bouton={t('dossierDetail.cloturer')}
            confirmation={t('dossierDetail.leDossierSeraClotureDefinitivement')}
            executer={(motif) => cloturerDossier(dossier.id, motif)}
            onFait={onFait}
          />
        </Card>
      )
    case 'OBSERVATION_EMISE':
      return <Alert tone="info">{t('dossierDetail.uneObservationAttendLaReponseDu')}</Alert>
    case 'MISE_EN_DEMEURE':
      return (
        <Card>
          <Alert tone="warning">
            {t('dossierDetail.leDeclarantAEteMisEn', { formatDate: formatDate(dossier.observations.find((o) => o.enAttente)?.echeanceRegularisation ?? null) })}
          </Alert>
          <TexteAction
            titre={t('dossierDetail.transmettreAuParquet')}
            libelle={t('dossierDetail.motifDeLaTransmission')}
            aide={t('dossierDetail.possibleUneFoisLeDelaiDe', { MOTIF_MAX })}
            max={MOTIF_MAX}
            bouton={t('dossierDetail.transmettreAuParquet')}
            confirmation={t('dossierDetail.leDossierSeraTransmisAuParquet')}
            executer={(motif) => transmettreAuParquet(dossier.id, motif)}
            onFait={onFait}
          />
        </Card>
      )
    case 'CLOTURE':
      return (
        <Alert tone="success" title={t('dossierDetail.dossierCloture')}>
          {t('dossierDetail.clotureLePar', { clotureLe: formatDate(dossier.clotureLe) })} {dossier.cloturePar} : {dossier.motifCloture}
        </Alert>
      )
    case 'TRANSMIS_PARQUET':
      return (
        <Alert tone="danger" title={t('dossierDetail.dossierTransmisAuParquet')}>
          {t('dossierDetail.transmisLePar', { transmisLe: formatDate(dossier.transmisLe) })} {dossier.transmisPar} : {dossier.motifTransmission}
        </Alert>
      )
  }
}

function Observations({ observations }: { observations: ObservationDossier[] }) {
  const t = useT()
  if (observations.length === 0) return <p>{t('dossierDetail.aucuneObservationEmise')}</p>
  return (
    <div className="dop-stack">
      {observations.map((o) => (
        <Card key={o.id}>
          <p style={{ marginTop: 0 }}>
            {riche(t('dossierDetail.leParReponseAttendueAvantLe', { emiseLe: formatDate(o.emiseLe), auteur: o.auteur, echeance: formatDate(o.echeance) }), [(c) => <strong>{c}</strong>])}
          </p>
          <p className="dop-pre">{o.texte}</p>
          {o.miseEnDemeureLe && (
            <Alert tone="warning">
              {t('dossierDetail.miseEnDemeureLeRegularisationPossible', { miseEnDemeureLe: formatDate(o.miseEnDemeureLe), echeanceRegularisation: formatDate(o.echeanceRegularisation) })}
            </Alert>
          )}
          {o.reponse ? (
            <>
              <p>
                {riche(t('dossierDetail.reponseDuDeclarantLe', { repondueLe: formatDate(o.repondueLe) }), [(c) => <strong>{c}</strong>])}
                {o.horsDelai ? t('dossierDetail.horsDelai') : ''} :
              </p>
              <p className="dop-pre">{o.reponse}</p>
            </>
          ) : (
            <p>
              <StatusBadge tone="warning">{t('dossierDetail.enAttenteDeReponse')}</StatusBadge>
            </p>
          )}
        </Card>
      ))}
    </div>
  )
}

function Declaration({ declarationId }: { declarationId: number }) {
  const t = useT()
  const examen = useApi(() => lireDeclarationEnExamen(declarationId), [declarationId])
  return (
    <Chargement etat={examen} recharger={examen.recharger} libelle={t('dossierDetail.chargementDeLaDeclaration')}>
      {(d) => <ContenuDeclaration examen={d} />}
    </Chargement>
  )
}

function ContenuDeclaration({ examen }: { examen: DeclarationExamen }) {
  const t = useT()
  const { declaration } = examen
  return (
    <div className="dop-stack">
      {declaration.observations && (
        <Card>
          <h3 style={{ marginTop: 0 }}>{t('dossierDetail.observationsDuDeclarant')}</h3>
          <p className="dop-pre">{declaration.observations}</p>
        </Card>
      )}
      <Section titre={t('dossierDetail.biensImmobiliers')} config={SECTION_IMMOBILIERS} elements={examen.biensImmobiliers} />
      <Section titre={t('dossierDetail.biensMobiliers')} config={SECTION_MOBILIERS} elements={examen.biensMobiliers.biens} total={examen.biensMobiliers.total} />
      <Section titre={t('dossierDetail.revenus')} config={SECTION_REVENUS} elements={examen.revenus.revenus} total={examen.revenus.total} />
      <Section titre={t('dossierDetail.conjointEtEnfantsMineurs')} config={SECTION_FAMILLE} elements={examen.beneficiaires} />
    </div>
  )
}

function Section<T extends { id: number }, D>({
  titre,
  config,
  elements,
  total,
}: {
  titre: string
  config: ConfigSection<T, D>
  elements: T[]
  total?: number
}) {
  const t = useT()
  return (
    <section>
      <h3>{titre}</h3>
      {elements.length === 0 ? (
        <p>{t(config.aucun)}.</p>
      ) : (
        <Table caption={t('dossierDetail.elementS', { titre, nombre: elements.length })}>
          <thead>
            <tr>
              {config.colonnes.map((c) => (
                <th key={c.titre} scope="col">
                  {t(c.titre)}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {elements.map((e) => (
              <tr key={e.id}>
                {config.colonnes.map((c) => (
                  <td key={c.titre}>{c.valeur(e, t) as ReactNode}</td>
                ))}
              </tr>
            ))}
          </tbody>
        </Table>
      )}
      {total !== undefined && elements.length > 0 && (
        <p>
          <strong>{t('dossierDetail.total')}</strong> {montant(total)}
        </p>
      )}
    </section>
  )
}

function Pieces({ declarationId }: { declarationId: number }) {
  const t = useT()
  const pieces = useApi(() => listerPiecesEnExamen(declarationId), [declarationId])
  const [erreur, setErreur] = useState<string | null>(null)

  async function telecharger(pieceId: string, nom: string) {
    setErreur(null)
    try {
      const { blob, filename } = await telechargerPieceEnExamen(declarationId, pieceId)
      enregistrerFichier(blob, filename ?? nom)
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : t('dossierDetail.telechargementImpossibleReessayez'))
    }
  }

  return (
    <Chargement etat={pieces} recharger={pieces.recharger} libelle={t('dossierDetail.chargementDesPieces')}>
      {(liste) =>
        liste.length === 0 ? (
          <p>{t('dossierDetail.aucunePieceJointeACetteDeclaration')}</p>
        ) : (
          <>
            {erreur && <Alert tone="danger">{erreur}</Alert>}
            <Table caption={t('dossierDetail.pieceSJustificativeS', { nombre: liste.length })}>
              <thead>
                <tr>
                  <th scope="col">{t('dossierDetail.fichier')}</th>
                  <th scope="col">{t('dossierDetail.taille')}</th>
                  <th scope="col">{t('dossierDetail.deposeeLe')}</th>
                  <th scope="col">
                    <span className="ds-visually-hidden">{t('dossierDetail.action')}</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {liste.map((p) => (
                  <tr key={p.id}>
                    <td>{p.nomFichier}</td>
                    <td>{tailleLisible(p.taille)}</td>
                    <td>{formatDateHeure(p.deposeeLe)}</td>
                    <td>
                      <Button variant="secondary" onClick={() => void telecharger(p.id, p.nomFichier)}>
                        {t('dossierDetail.telecharger')}
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          </>
        )
      }
    </Chargement>
  )
}

function Historique({ id, version }: { id: number; version: number }) {
  const t = useT()
  const etapes = useApi(() => historiqueDossier(id), [id, version])
  return (
    <Chargement etat={etapes} recharger={etapes.recharger} libelle={t('dossierDetail.chargementDeLHistorique')}>
      {(liste) => (
        <ol className="dop-historique">
          {liste.map((e, i) => (
            <li key={i}>
              <strong>{formatDateHeure(e.survenueLe)}</strong> : {e.libelle} <span className="dop-muted">({e.acteur})</span>
            </li>
          ))}
        </ol>
      )}
    </Chargement>
  )
}

export default DossierDetail
