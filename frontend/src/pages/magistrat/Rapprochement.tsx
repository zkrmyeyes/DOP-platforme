import { useState } from 'react'
import type { FormEvent } from 'react'
import { lireRapprochement, qualifierEcart } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { DecisionSurEcart, EcartRapprochement, RapprochementResponse, RisqueDeclaration, StatutDossier } from '../../api/types'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Alert, Button, Card, Field, Select, StatusBadge } from '../../design-system'
import { formatDateHeure } from '../../format'
import { riche, useT } from '../../i18n'
import {
  CORRESPONDANCE_LABELS,
  FACTEUR_RISQUE_LABELS,
  FACTEUR_RISQUE_VALEURS,
  NIVEAU_RISQUE_LABELS,
  NIVEAU_RISQUE_TONES,
  SOURCE_LABELS,
  STATUT_ECART_LABELS,
  STATUT_ECART_TONES,
  TYPE_ECART_LABELS,
} from './libelles'

const MOTIF_MAX = 1000
const DECISIONS: readonly DecisionSurEcart[] = ['FAUX_POSITIF', 'CONFIRME']

/** Statuts où le magistrat qualifie les écarts : examen ouvert, et dossier pas encore définitif (comme le serveur). */
function qualifiable(statut: StatutDossier): boolean {
  return statut !== 'OUVERT' && statut !== 'CLOTURE' && statut !== 'TRANSMIS_PARQUET'
}

// S31 à S33 : rapprochement de la déclaration avec les données de la DGI, de l'ANCFCC et de la NARSA (reconciliation-
// service), écarts détectés avec leur détail (S32), puis qualification de chacun par le magistrat : faux positif ou
// confirmé, avec un motif, tracée dans l'historique du dossier (S33). Le serveur reste juge de chaque décision.
// S34/S36 : score de risque de la déclaration, calculé avec le rapprochement, et les facteurs qui l'expliquent.
export function Rapprochement({ dossierId, statut, onQualifie }: { dossierId: number; statut: StatutDossier; onQualifie: () => void }) {
  const t = useT()
  const chargement = useApi(() => lireRapprochement(dossierId), [dossierId])
  return (
    <Chargement etat={chargement} recharger={chargement.recharger} libelle={t('rapprochement.chargement')}>
      {(r) => <Resultat initial={r} dossierId={dossierId} statut={statut} actualiser={chargement.recharger} onQualifie={onQualifie} />}
    </Chargement>
  )
}

function Resultat({
  initial,
  dossierId,
  statut,
  actualiser,
  onQualifie,
}: {
  initial: RapprochementResponse
  dossierId: number
  statut: StatutDossier
  actualiser: () => void
  onQualifie: () => void
}) {
  const t = useT()
  const [r, setR] = useState(initial)
  if (!r.effectue)
    return (
      <Card>
        <p style={{ marginTop: 0 }}>{t('rapprochement.enCours')}</p>
        <Button variant="secondary" onClick={actualiser}>
          {t('rapprochement.actualiser')}
        </Button>
      </Card>
    )

  async function qualifier(ecart: EcartRapprochement, decision: DecisionSurEcart, motif: string) {
    setR(await qualifierEcart(dossierId, ecart.id, decision, motif))
    onQualifie()
  }

  const sources = r.sources.map((s) => t(SOURCE_LABELS[s.code])).join(', ')
  return (
    <div className="dop-stack">
      <Card>
        <p style={{ marginTop: 0 }}>{t('rapprochement.effectueLe', { date: formatDateHeure(r.effectueLe), sources })}</p>
        {r.nombreEcarts === 0 ? (
          <Alert tone="success">{t('rapprochement.aucunEcart')}</Alert>
        ) : (
          <>
            <p>
              <strong>{t('rapprochement.ecartsDetectes', { nombre: r.nombreEcarts, aExaminer: r.aExaminer })}</strong>
            </p>
            <p className="dop-muted">{t('rapprochement.unEcartNEstPasUneAccusation')}</p>
            {statut === 'OUVERT' && <Alert tone="info">{t('rapprochement.ouvrezLExamenPourQualifier')}</Alert>}
            {!qualifiable(statut) && statut !== 'OUVERT' && <Alert tone="info">{t('rapprochement.dossierDefinitif')}</Alert>}
          </>
        )}
      </Card>
      {r.risque && <ScoreDeRisque risque={r.risque} />}
      {r.ecarts.map((e) => (
        <Ecart key={e.id} ecart={e} modifiable={qualifiable(statut)} qualifier={(decision, motif) => qualifier(e, decision, motif)} />
      ))}
    </div>
  )
}

/** Valeur d'un indicateur, à la française (au plus une décimale : 6,4 années de revenus). */
function nombre(valeur: number): string {
  return valeur.toLocaleString('fr-FR', { maximumFractionDigits: 1 })
}

/**
 * S34/S36 : score de 0 à 100 et son niveau, puis ses facteurs principaux (au plus trois, du plus fort au plus faible),
 * chacun avec la valeur de la déclaration et sa part de la hausse du score. Une aide pour ordonner les contrôles.
 */
function ScoreDeRisque({ risque }: { risque: RisqueDeclaration }) {
  const t = useT()
  return (
    <Card>
      <h3 style={{ marginTop: 0 }}>{t('risque.titre')}</h3>
      <p className="dop-score">
        <strong>{t('risque.scoreSur100', { score: risque.score })}</strong>{' '}
        <StatusBadge tone={NIVEAU_RISQUE_TONES[risque.niveau]}>{t(NIVEAU_RISQUE_LABELS[risque.niveau])}</StatusBadge>
      </p>
      <p className="dop-muted">{t('risque.avertissement', { modele: risque.modele })}</p>
      <h4>{t('risque.facteursPrincipaux')}</h4>
      {risque.facteurs.length === 0 ? (
        <p>{t('risque.aucunFacteur')}</p>
      ) : (
        <>
          <p className="dop-muted">{t('risque.explicationFacteurs')}</p>
          <ol className="dop-historique">
            {risque.facteurs.map((f) => (
              <li key={f.code}>
                {riche(
                  t('risque.facteur', {
                    libelle: t(FACTEUR_RISQUE_LABELS[f.code]),
                    valeur: t(FACTEUR_RISQUE_VALEURS[f.code], { valeur: nombre(f.valeur) }),
                    part: f.part,
                  }),
                  [(c) => <strong>{c}</strong>],
                )}
              </li>
            ))}
          </ol>
        </>
      )}
    </Card>
  )
}

function Ecart({
  ecart,
  modifiable,
  qualifier,
}: {
  ecart: EcartRapprochement
  modifiable: boolean
  qualifier: (decision: DecisionSurEcart, motif: string) => Promise<void>
}) {
  const t = useT()
  return (
    <Card>
      <h3 style={{ marginTop: 0 }}>{t('rapprochement.ecartN', { id: ecart.id, type: t(TYPE_ECART_LABELS[ecart.type]) })}</h3>
      <dl className="dop-dl">
        <dt>{t('rapprochement.qualification')}</dt>
        <dd>
          <StatusBadge tone={STATUT_ECART_TONES[ecart.statut]}>{t(STATUT_ECART_LABELS[ecart.statut])}</StatusBadge>
        </dd>
        <dt>{t('rapprochement.administration')}</dt>
        <dd>{t(SOURCE_LABELS[ecart.source])}</dd>
        <dt>{t('rapprochement.reference')}</dt>
        <dd>{ecart.reference}</dd>
        <dt>{t('rapprochement.rattachement')}</dt>
        <dd>{t(CORRESPONDANCE_LABELS[ecart.correspondance])}</dd>
      </dl>
      {ecart.correspondance === 'NOM' && <Alert tone="warning">{t('rapprochement.homonymiePossible')}</Alert>}
      <p className="dop-pre">{ecart.detail}</p>
      {ecart.decisions.length > 0 && (
        <>
          <h4>{t('rapprochement.decisions')}</h4>
          <ol className="dop-historique">
            {ecart.decisions.map((d, i) => (
              <li key={i}>
                {riche(t('rapprochement.decisionLePar', { decision: t(STATUT_ECART_LABELS[d.decision]), date: formatDateHeure(d.decideLe), magistrat: d.magistrat }), [
                  (c) => <strong>{c}</strong>,
                ])}
                <p className="dop-pre">{d.motif}</p>
              </li>
            ))}
          </ol>
        </>
      )}
      {modifiable && <Qualification aReviser={ecart.statut !== 'A_EXAMINER'} qualifier={qualifier} />}
    </Card>
  )
}

function Qualification({ aReviser, qualifier }: { aReviser: boolean; qualifier: (decision: DecisionSurEcart, motif: string) => Promise<void> }) {
  const t = useT()
  const [decision, setDecision] = useState<DecisionSurEcart | ''>('')
  const [motif, setMotif] = useState('')
  const [erreurs, setErreurs] = useState<{ decision?: string; motif?: string }>({})
  const [refus, setRefus] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  async function envoyer(e: FormEvent) {
    e.preventDefault()
    const propre = motif.trim()
    const constats = {
      decision: decision ? undefined : t('rapprochement.choisissezUneDecision'),
      motif:
        propre.length < 3
          ? t('texteAction.saisissezAuMoins3Caracteres')
          : propre.length > MOTIF_MAX
            ? t('texteAction.caracteresMaximum', { max: MOTIF_MAX })
            : undefined,
    }
    setErreurs(constats)
    if (!decision || constats.motif) return
    setEnvoi(true)
    setRefus(null)
    try {
      await qualifier(decision, propre)
      setDecision('')
      setMotif('')
    } catch (error) {
      setRefus(error instanceof ApiError ? error.message : t('rapprochement.qualificationImpossibleReessayez'))
    } finally {
      setEnvoi(false)
    }
  }

  return (
    <form className="dop-subform" onSubmit={(e) => void envoyer(e)} noValidate>
      <h4 style={{ marginTop: 0 }}>{aReviser ? t('rapprochement.revoirLaQualification') : t('rapprochement.qualifierLEcart')}</h4>
      {refus && <Alert tone="danger">{refus}</Alert>}
      <Field label={t('rapprochement.decision')} error={erreurs.decision}>
        <Select value={decision} onChange={(e) => setDecision(e.target.value as DecisionSurEcart | '')}>
          <option value="">{t('rapprochement.choisir')}</option>
          {DECISIONS.map((d) => (
            <option key={d} value={d}>
              {t(STATUT_ECART_LABELS[d])}
            </option>
          ))}
        </Select>
      </Field>
      <Field label={t('rapprochement.motifDeLaDecision')} help={t('rapprochement.leMotifEstTraceDansLHistorique', { MOTIF_MAX })} error={erreurs.motif}>
        <textarea className="ds-input dop-textarea" rows={3} maxLength={MOTIF_MAX} value={motif} onChange={(e) => setMotif(e.target.value)} />
      </Field>
      <div className="ds-actions">
        <Button type="submit" disabled={envoi}>
          {envoi ? t('rapprochement.enregistrement') : t('rapprochement.enregistrerLaDecision')}
        </Button>
      </div>
    </form>
  )
}
