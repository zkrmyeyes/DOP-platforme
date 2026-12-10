import { useLayoutEffect, useState } from 'react'
import type { MutableRefObject } from 'react'
import { sauvegarderBrouillon } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { DeclarationResponse, UpdateBrouillonRequest } from '../../api/types'
import { Alert, Button, Field, Input } from '../../design-system'
import { formatDate, formatDateHeure } from '../../format'
import { TYPE_LABELS } from './libelles'

/** Vérification avant de quitter une étape : true si l'on peut passer à la suivante. */
export type Garde = () => Promise<boolean>

const ANNEE_MIN = 2000
const ANNEE_MAX = 2100

// Étape 1 (S44) : informations générales du brouillon, enregistrées avant de passer à l'étape suivante.
export function SectionGenerale({
  declaration,
  lectureSeule,
  onEnregistree,
  gardeRef,
}: {
  declaration: DeclarationResponse
  lectureSeule: boolean
  onEnregistree: (d: DeclarationResponse) => void
  gardeRef: MutableRefObject<Garde>
}) {
  const [annee, setAnnee] = useState(declaration.anneeReference?.toString() ?? '')
  const [observations, setObservations] = useState(declaration.observations ?? '')
  const [dateCessation, setDateCessation] = useState(declaration.dateCessation ?? '')
  const [erreurs, setErreurs] = useState<{ annee?: string; dateCessation?: string; observations?: string }>({})
  const [message, setMessage] = useState<{ ton: 'success' | 'danger'; texte: string } | null>(null)
  const [envoi, setEnvoi] = useState(false)
  const cessation = declaration.type === 'CESSATION'

  function verifier() {
    const suivantes: typeof erreurs = {}
    const n = Number(annee)
    if (!annee.trim()) suivantes.annee = "L'année de référence est obligatoire."
    else if (!Number.isInteger(n) || n < ANNEE_MIN || n > ANNEE_MAX)
      suivantes.annee = `Saisissez une année entre ${ANNEE_MIN} et ${ANNEE_MAX}.`
    if (cessation && !dateCessation) suivantes.dateCessation = 'La date de cessation de fonctions est obligatoire.'
    if (observations.length > 2000) suivantes.observations = '2000 caractères maximum.'
    setErreurs(suivantes)
    return Object.keys(suivantes).length === 0
  }

  const inchange =
    annee === (declaration.anneeReference?.toString() ?? '') &&
    observations === (declaration.observations ?? '') &&
    dateCessation === (declaration.dateCessation ?? '')

  async function enregistrer(): Promise<boolean> {
    if (lectureSeule) return true
    if (!verifier()) return false
    if (inchange) return true
    setEnvoi(true)
    setMessage(null)
    const donnees: UpdateBrouillonRequest = {
      anneeReference: Number(annee),
      observations,
      version: declaration.version,
      ...(cessation ? { dateCessation } : {}),
    }
    try {
      onEnregistree(await sauvegarderBrouillon(declaration.id, donnees))
      setMessage({ ton: 'success', texte: 'Brouillon enregistré.' })
      return true
    } catch (error) {
      const conflit = error instanceof ApiError && error.status === 409
      setMessage({
        ton: 'danger',
        texte: conflit
          ? 'Cette déclaration a été modifiée ailleurs (autre onglet ou appareil). Rechargez la page pour reprendre la dernière version.'
          : error instanceof ApiError
            ? error.message
            : 'Enregistrement impossible. Réessayez.',
      })
      return false
    } finally {
      setEnvoi(false)
    }
  }
  // Branchée pendant le commit (useLayoutEffect), pas après : un clic sur « Étape suivante »
  // juste après l'affichage doit déjà passer par cette vérification.
  useLayoutEffect(() => {
    gardeRef.current = enregistrer
  })

  return (
    <>
      <dl className="dop-dl">
        <dt>Type</dt>
        <dd>{TYPE_LABELS[declaration.type]}</dd>
        {declaration.echeanceDepot && (
          <>
            <dt>À déposer avant le</dt>
            <dd>{formatDate(declaration.echeanceDepot)}</dd>
          </>
        )}
        <dt>Dernier enregistrement</dt>
        <dd>{formatDateHeure(declaration.derniereSauvegarde ?? declaration.createdAt)}</dd>
      </dl>
      {message && <Alert tone={message.ton}>{message.texte}</Alert>}
      <Field
        label="Année de référence"
        help="Année des revenus déclarés (en général, l'année précédant la déclaration)."
        error={erreurs.annee}
      >
        <Input inputMode="numeric" maxLength={4} value={annee} disabled={lectureSeule} onChange={(e) => setAnnee(e.target.value)} />
      </Field>
      {cessation && (
        <Field label="Date de cessation de fonctions" error={erreurs.dateCessation}>
          <Input type="date" value={dateCessation} disabled={lectureSeule} onChange={(e) => setDateCessation(e.target.value)} />
        </Field>
      )}
      <Field label="Observations (facultatif)" help="2000 caractères au plus." error={erreurs.observations}>
        <textarea
          className="ds-input dop-textarea"
          rows={4}
          maxLength={2000}
          value={observations}
          disabled={lectureSeule}
          onChange={(e) => setObservations(e.target.value)}
        />
      </Field>
      {!lectureSeule && (
        <div className="ds-actions">
          <Button variant="secondary" disabled={envoi} onClick={() => void enregistrer()}>
            {envoi ? 'Enregistrement…' : 'Enregistrer le brouillon'}
          </Button>
        </div>
      )}
    </>
  )
}
