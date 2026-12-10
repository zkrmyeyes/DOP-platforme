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
import { TexteAction } from './TexteAction'

const TEXTE_MAX = 4000
const MOTIF_MAX = 1000

// S46 : vue détaillée d'un dossier du ressort (déclaration, pièces, observations, historique) et actions du
// magistrat selon le statut. Le serveur reste juge de chaque transition (S26 à S30, S72).
function DossierDetail() {
  const id = Number(useParams().id)
  const chargement = useApi(() => lireDossier(id), [id])
  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: 'Dossiers', href: '#/dossiers' }, { label: 'Dossier' }]} />
      <Chargement etat={chargement} recharger={chargement.recharger} libelle="Chargement du dossier…">
        {(dossier) => <Dossier initial={dossier} />}
      </Chargement>
    </>
  )
}

function Dossier({ initial }: { initial: DossierResponse }) {
  const [dossier, setDossier] = useState(initial)
  const [versionHistorique, setVersionHistorique] = useState(0)
  const mettreAJour = (d: DossierResponse) => {
    setDossier(d)
    setVersionHistorique((v) => v + 1)
  }
  return (
    <>
      <Banner
        title={`Dossier ${dossier.numeroDepot ?? `n° ${dossier.id}`}`}
        subtitle={`${TYPE_LABELS[dossier.typeDeclaration] ?? dossier.typeDeclaration}${dossier.anneeReference ? ` ${dossier.anneeReference}` : ''} · ${dossier.declarantEmail}`}
      />
      <main className="ds-container dop-stack">
        <Card>
          <dl className="dop-dl">
            <dt>Statut</dt>
            <dd>
              <StatusBadge tone={STATUT_DOSSIER_TONES[dossier.statut]}>{STATUT_DOSSIER_LABELS[dossier.statut]}</StatusBadge>
            </dd>
            <dt>Ressort</dt>
            <dd>{dossier.libelleRessort}</dd>
            <dt>Déposée le</dt>
            <dd>{formatDateHeure(dossier.soumiseLe)}</dd>
            {dossier.categorieAssujetti && (
              <>
                <dt>Catégorie</dt>
                <dd>{dossier.categorieAssujetti}</dd>
              </>
            )}
            {dossier.examinateur && (
              <>
                <dt>Examen ouvert par</dt>
                <dd>
                  {dossier.examinateur}, le {formatDate(dossier.examenDebuteLe)}
                </dd>
              </>
            )}
          </dl>
        </Card>

        <Actions dossier={dossier} onFait={mettreAJour} />

        <h2>Observations</h2>
        <Observations observations={dossier.observations} />

        <h2>Déclaration</h2>
        <Declaration declarationId={dossier.declarationId} />

        <h2>Pièces justificatives</h2>
        <Pieces declarationId={dossier.declarationId} />

        <h2>Historique</h2>
        <Historique id={dossier.id} version={versionHistorique} />
      </main>
    </>
  )
}

function Actions({ dossier, onFait }: { dossier: DossierResponse; onFait: (d: DossierResponse) => void }) {
  const [erreur, setErreur] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  async function commencer() {
    setEnvoi(true)
    setErreur(null)
    try {
      onFait(await ouvrirExamen(dossier.id))
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : "Ouverture de l'examen impossible. Réessayez.")
    } finally {
      setEnvoi(false)
    }
  }

  switch (dossier.statut) {
    case 'OUVERT':
      return (
        <Card>
          <p style={{ marginTop: 0 }}>Ce dossier n'est pas encore examiné. Ouvrir l'examen vous le rattache et en informe le suivi.</p>
          {erreur && <Alert tone="danger">{erreur}</Alert>}
          <Button onClick={() => void commencer()} disabled={envoi}>
            {envoi ? 'Ouverture…' : "Ouvrir l'examen"}
          </Button>
        </Card>
      )
    case 'EN_EXAMEN':
    case 'REPONSE_RECUE':
      return (
        <Card>
          <TexteAction
            titre="Émettre une observation"
            libelle="Observation adressée au déclarant"
            aide={`Le déclarant est prévenu et dispose d'un délai pour répondre. ${TEXTE_MAX} caractères au plus.`}
            max={TEXTE_MAX}
            bouton="Envoyer l'observation"
            executer={(texte) => emettreObservation(dossier.id, texte)}
            onFait={onFait}
          />
          <TexteAction
            titre="Clôturer le dossier"
            libelle="Conclusion de l'examen"
            aide={`Après la clôture, le dossier ne peut plus être modifié. ${MOTIF_MAX} caractères au plus.`}
            max={MOTIF_MAX}
            bouton="Clôturer"
            confirmation="Le dossier sera clôturé définitivement. Confirmez-vous la clôture ?"
            executer={(motif) => cloturerDossier(dossier.id, motif)}
            onFait={onFait}
          />
        </Card>
      )
    case 'OBSERVATION_EMISE':
      return <Alert tone="info">Une observation attend la réponse du déclarant. Les autres actions reprennent après sa réponse.</Alert>
    case 'MISE_EN_DEMEURE':
      return (
        <Card>
          <Alert tone="warning">
            Le déclarant a été mis en demeure. Il peut régulariser jusqu'au{' '}
            {formatDate(dossier.observations.find((o) => o.enAttente)?.echeanceRegularisation ?? null)}.
          </Alert>
          <TexteAction
            titre="Transmettre au parquet"
            libelle="Motif de la transmission"
            aide={`Possible une fois le délai de régularisation écoulé. Statut définitif. ${MOTIF_MAX} caractères au plus.`}
            max={MOTIF_MAX}
            bouton="Transmettre au parquet"
            confirmation="Le dossier sera transmis au parquet et ne pourra plus être modifié. Confirmez-vous la transmission ?"
            executer={(motif) => transmettreAuParquet(dossier.id, motif)}
            onFait={onFait}
          />
        </Card>
      )
    case 'CLOTURE':
      return (
        <Alert tone="success" title="Dossier clôturé">
          Clôturé le {formatDate(dossier.clotureLe)} par {dossier.cloturePar} : {dossier.motifCloture}
        </Alert>
      )
    case 'TRANSMIS_PARQUET':
      return (
        <Alert tone="danger" title="Dossier transmis au parquet">
          Transmis le {formatDate(dossier.transmisLe)} par {dossier.transmisPar} : {dossier.motifTransmission}
        </Alert>
      )
  }
}

function Observations({ observations }: { observations: ObservationDossier[] }) {
  if (observations.length === 0) return <p>Aucune observation émise.</p>
  return (
    <div className="dop-stack">
      {observations.map((o) => (
        <Card key={o.id}>
          <p style={{ marginTop: 0 }}>
            <strong>Le {formatDate(o.emiseLe)}</strong>, par {o.auteur} (réponse attendue avant le {formatDate(o.echeance)})
          </p>
          <p className="dop-pre">{o.texte}</p>
          {o.miseEnDemeureLe && (
            <Alert tone="warning">
              Mise en demeure le {formatDate(o.miseEnDemeureLe)}, régularisation possible jusqu'au {formatDate(o.echeanceRegularisation)}.
            </Alert>
          )}
          {o.reponse ? (
            <>
              <p>
                <strong>Réponse du déclarant</strong>, le {formatDate(o.repondueLe)}
                {o.horsDelai ? ' (hors délai)' : ''} :
              </p>
              <p className="dop-pre">{o.reponse}</p>
            </>
          ) : (
            <p>
              <StatusBadge tone="warning">En attente de réponse</StatusBadge>
            </p>
          )}
        </Card>
      ))}
    </div>
  )
}

function Declaration({ declarationId }: { declarationId: number }) {
  const examen = useApi(() => lireDeclarationEnExamen(declarationId), [declarationId])
  return (
    <Chargement etat={examen} recharger={examen.recharger} libelle="Chargement de la déclaration…">
      {(d) => <ContenuDeclaration examen={d} />}
    </Chargement>
  )
}

function ContenuDeclaration({ examen }: { examen: DeclarationExamen }) {
  const { declaration } = examen
  return (
    <div className="dop-stack">
      {declaration.observations && (
        <Card>
          <h3 style={{ marginTop: 0 }}>Observations du déclarant</h3>
          <p className="dop-pre">{declaration.observations}</p>
        </Card>
      )}
      <Section titre="Biens immobiliers" config={SECTION_IMMOBILIERS} elements={examen.biensImmobiliers} />
      <Section titre="Biens mobiliers" config={SECTION_MOBILIERS} elements={examen.biensMobiliers.biens} total={examen.biensMobiliers.total} />
      <Section titre="Revenus" config={SECTION_REVENUS} elements={examen.revenus.revenus} total={examen.revenus.total} />
      <Section titre="Conjoint et enfants mineurs" config={SECTION_FAMILLE} elements={examen.beneficiaires} />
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
  return (
    <section>
      <h3>{titre}</h3>
      {elements.length === 0 ? (
        <p>{config.aucun}.</p>
      ) : (
        <Table caption={`${titre} : ${elements.length} élément(s)`}>
          <thead>
            <tr>
              {config.colonnes.map((c) => (
                <th key={c.titre} scope="col">
                  {c.titre}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {elements.map((e) => (
              <tr key={e.id}>
                {config.colonnes.map((c) => (
                  <td key={c.titre}>{c.valeur(e) as ReactNode}</td>
                ))}
              </tr>
            ))}
          </tbody>
        </Table>
      )}
      {total !== undefined && elements.length > 0 && (
        <p>
          <strong>Total :</strong> {montant(total)}
        </p>
      )}
    </section>
  )
}

function Pieces({ declarationId }: { declarationId: number }) {
  const pieces = useApi(() => listerPiecesEnExamen(declarationId), [declarationId])
  const [erreur, setErreur] = useState<string | null>(null)

  async function telecharger(pieceId: string, nom: string) {
    setErreur(null)
    try {
      const { blob, filename } = await telechargerPieceEnExamen(declarationId, pieceId)
      enregistrerFichier(blob, filename ?? nom)
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : 'Téléchargement impossible. Réessayez.')
    }
  }

  return (
    <Chargement etat={pieces} recharger={pieces.recharger} libelle="Chargement des pièces…">
      {(liste) =>
        liste.length === 0 ? (
          <p>Aucune pièce jointe à cette déclaration.</p>
        ) : (
          <>
            {erreur && <Alert tone="danger">{erreur}</Alert>}
            <Table caption={`${liste.length} pièce(s) justificative(s)`}>
              <thead>
                <tr>
                  <th scope="col">Fichier</th>
                  <th scope="col">Taille</th>
                  <th scope="col">Déposée le</th>
                  <th scope="col">
                    <span className="ds-visually-hidden">Action</span>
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
                        Télécharger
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
  const etapes = useApi(() => historiqueDossier(id), [id, version])
  return (
    <Chargement etat={etapes} recharger={etapes.recharger} libelle="Chargement de l'historique…">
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
