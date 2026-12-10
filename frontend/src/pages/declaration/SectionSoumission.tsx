import { useState } from 'react'
import { lireDeclaration, soumettreDeclaration, telechargerRecepisse } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { DeclarationResponse } from '../../api/types'
import { Alert, Button, CheckboxField, Modal } from '../../design-system'
import { formatDateHeure } from '../../format'
import { enregistrerFichier } from '../../utils/fichiers'
import { useT } from '../../i18n'
import type { Traduire } from '../../i18n'

// S45 : confirmation avant la soumission (attestation sur l'honneur, puis fenêtre de confirmation), dépôt, et
// téléchargement du récépissé PDF signé (S24).

/** Message lisible pour une soumission refusée (déclaration incomplète, liste non validée, version périmée…). */
function messageRefus(error: unknown, t: Traduire): string {
  if (!(error instanceof ApiError)) return t('sectionSoumission.soumissionImpossible')
  const corps = error.body as { details?: { message?: string }[]; manquants?: { message?: string }[] } | null
  const details = [...(corps?.details ?? []), ...(corps?.manquants ?? [])]
    .map((d) => d.message)
    .filter((m): m is string => Boolean(m))
  return details.length > 0 ? `${error.message} : ${details.join(' ; ')}.` : error.message
}

export function BoutonRecepisse({ declaration }: { declaration: DeclarationResponse }) {
  const t = useT()
  const [erreur, setErreur] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  async function telecharger() {
    setEnvoi(true)
    setErreur(null)
    try {
      const { blob, filename } = await telechargerRecepisse(declaration.id)
      enregistrerFichier(blob, filename ?? `recepisse-${declaration.numeroDepot ?? declaration.id}.pdf`)
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : t('sectionSoumission.telechargementImpossibleReessayez'))
    } finally {
      setEnvoi(false)
    }
  }

  return (
    <>
      <Button onClick={() => void telecharger()} disabled={envoi}>
        {envoi ? t('sectionSoumission.preparationDuRecepisse') : t('sectionSoumission.telechargerLeRecepissePdfSigne')}
      </Button>
      {erreur && <Alert tone="danger">{erreur}</Alert>}
    </>
  )
}

export function Depot({ declaration }: { declaration: DeclarationResponse }) {
  const t = useT()
  return (
    <div className="dop-stack">
      <Alert tone="success" title={t('sectionSoumission.declarationDeposee')}>
        {t('sectionSoumission.deposeeLeSousLeNumero', { soumiseLe: formatDateHeure(declaration.soumiseLe) })} <strong>{declaration.numeroDepot}</strong>
        {declaration.horsDelai ? t('sectionSoumission.horsDelai') : ''}{t('sectionSoumission.elleNePeutPlusEtreModifiee')}
      </Alert>
      <div>
        <BoutonRecepisse declaration={declaration} />
      </div>
    </div>
  )
}

export function SectionSoumission({
  declaration,
  onSoumise,
}: {
  declaration: DeclarationResponse
  onSoumise: (d: DeclarationResponse) => void
}) {
  const t = useT()
  const [atteste, setAtteste] = useState(false)
  const [erreurAttestation, setErreurAttestation] = useState<string | undefined>()
  const [confirmation, setConfirmation] = useState(false)
  const [erreur, setErreur] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  if (declaration.statut === 'SOUMISE') return <Depot declaration={declaration} />

  function demander() {
    if (!atteste) {
      setErreurAttestation(t('sectionSoumission.cochezLAttestationSurLHonneur'))
      return
    }
    setErreurAttestation(undefined)
    setConfirmation(true)
  }

  async function soumettre() {
    setEnvoi(true)
    setErreur(null)
    try {
      // version la plus récente (les sections ont pu modifier le brouillon) : verrou optimiste côté serveur
      const actuelle = await lireDeclaration(declaration.id)
      onSoumise(await soumettreDeclaration(declaration.id, actuelle.version))
    } catch (error) {
      setErreur(messageRefus(error, t))
    } finally {
      setEnvoi(false)
      setConfirmation(false)
    }
  }

  return (
    <>
      <p>
        {t('sectionSoumission.verifiezChaqueEtapeAvantDeSoumettre')}
      </p>
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <CheckboxField
        checked={atteste}
        onChange={(e) => setAtteste(e.target.checked)}
        error={erreurAttestation}
        label={t('sectionSoumission.jAttesteSurLHonneurL')}
      />
      <div className="ds-actions">
        <Button onClick={demander} disabled={envoi}>
          {t('sectionSoumission.soumettreMaDeclaration')}
        </Button>
      </div>
      <Modal
        open={confirmation}
        onClose={() => setConfirmation(false)}
        title={t('sectionSoumission.confirmerLaSoumission')}
        footer={
          <>
            <Button variant="secondary" onClick={() => setConfirmation(false)} disabled={envoi}>
              {t('sectionSoumission.revenirALaDeclaration')}
            </Button>
            <Button onClick={() => void soumettre()} disabled={envoi}>
              {envoi ? t('sectionSoumission.soumission') : t('sectionSoumission.ouiSoumettre')}
            </Button>
          </>
        }
      >
        <p>{t('sectionSoumission.uneFoisSoumiseVotreDeclarationNe')}</p>
      </Modal>
    </>
  )
}
