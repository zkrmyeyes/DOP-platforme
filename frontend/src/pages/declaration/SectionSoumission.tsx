import { useState } from 'react'
import { lireDeclaration, soumettreDeclaration, telechargerRecepisse } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { DeclarationResponse } from '../../api/types'
import { Alert, Button, CheckboxField, Modal } from '../../design-system'
import { formatDateHeure } from '../../format'
import { enregistrerFichier } from '../../utils/fichiers'

// S45 : confirmation avant la soumission (attestation sur l'honneur, puis fenêtre de confirmation), dépôt, et
// téléchargement du récépissé PDF signé (S24).

/** Message lisible pour une soumission refusée (déclaration incomplète, liste non validée, version périmée…). */
function messageRefus(error: unknown): string {
  if (!(error instanceof ApiError)) return 'Soumission impossible. Réessayez.'
  const corps = error.body as { details?: { message?: string }[]; manquants?: { message?: string }[] } | null
  const details = [...(corps?.details ?? []), ...(corps?.manquants ?? [])]
    .map((d) => d.message)
    .filter((m): m is string => Boolean(m))
  return details.length > 0 ? `${error.message} : ${details.join(' ; ')}.` : error.message
}

export function BoutonRecepisse({ declaration }: { declaration: DeclarationResponse }) {
  const [erreur, setErreur] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  async function telecharger() {
    setEnvoi(true)
    setErreur(null)
    try {
      const { blob, filename } = await telechargerRecepisse(declaration.id)
      enregistrerFichier(blob, filename ?? `recepisse-${declaration.numeroDepot ?? declaration.id}.pdf`)
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : 'Téléchargement impossible. Réessayez.')
    } finally {
      setEnvoi(false)
    }
  }

  return (
    <>
      <Button onClick={() => void telecharger()} disabled={envoi}>
        {envoi ? 'Préparation du récépissé…' : 'Télécharger le récépissé (PDF signé)'}
      </Button>
      {erreur && <Alert tone="danger">{erreur}</Alert>}
    </>
  )
}

export function Depot({ declaration }: { declaration: DeclarationResponse }) {
  return (
    <div className="dop-stack">
      <Alert tone="success" title="Déclaration déposée">
        Déposée le {formatDateHeure(declaration.soumiseLe)} sous le numéro <strong>{declaration.numeroDepot}</strong>
        {declaration.horsDelai ? ' (hors délai)' : ''}. Elle ne peut plus être modifiée.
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
  const [atteste, setAtteste] = useState(false)
  const [erreurAttestation, setErreurAttestation] = useState<string | undefined>()
  const [confirmation, setConfirmation] = useState(false)
  const [erreur, setErreur] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  if (declaration.statut === 'SOUMISE') return <Depot declaration={declaration} />

  function demander() {
    if (!atteste) {
      setErreurAttestation("Cochez l'attestation sur l'honneur pour soumettre.")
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
      setErreur(messageRefus(error))
    } finally {
      setEnvoi(false)
      setConfirmation(false)
    }
  }

  return (
    <>
      <p>
        Vérifiez chaque étape avant de soumettre. Après la soumission, la déclaration est déposée et ne peut plus être
        modifiée ; un récépissé signé vous est remis.
      </p>
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <CheckboxField
        checked={atteste}
        onChange={(e) => setAtteste(e.target.checked)}
        error={erreurAttestation}
        label="J'atteste sur l'honneur l'exactitude et l'exhaustivité des informations déclarées."
      />
      <div className="ds-actions">
        <Button onClick={demander} disabled={envoi}>
          Soumettre ma déclaration
        </Button>
      </div>
      <Modal
        open={confirmation}
        onClose={() => setConfirmation(false)}
        title="Confirmer la soumission"
        footer={
          <>
            <Button variant="secondary" onClick={() => setConfirmation(false)} disabled={envoi}>
              Revenir à la déclaration
            </Button>
            <Button onClick={() => void soumettre()} disabled={envoi}>
              {envoi ? 'Soumission…' : 'Oui, soumettre'}
            </Button>
          </>
        }
      >
        <p>Une fois soumise, votre déclaration ne pourra plus être modifiée. Voulez-vous la soumettre maintenant ?</p>
      </Modal>
    </>
  )
}
