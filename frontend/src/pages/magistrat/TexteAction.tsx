import { useState } from 'react'
import type { FormEvent } from 'react'
import { ApiError } from '../../api/errors'
import type { DossierResponse } from '../../api/types'
import { Alert, Button, Field, Modal } from '../../design-system'
import { useT } from '../../i18n'

// Action du magistrat accompagnée d'un texte (observation, motif de clôture ou de transmission au parquet) :
// longueur vérifiée avant l'envoi, confirmation pour une action définitive, message du serveur en cas de refus.
export function TexteAction({
  titre,
  libelle,
  aide,
  max,
  bouton,
  confirmation,
  executer,
  onFait,
}: {
  titre: string
  libelle: string
  aide: string
  max: number
  bouton: string
  /** Texte de la fenêtre de confirmation, pour une action sans retour. */
  confirmation?: string
  executer: (texte: string) => Promise<DossierResponse>
  onFait: (d: DossierResponse) => void
}) {
  const t = useT()
  const [texte, setTexte] = useState('')
  const [erreur, setErreur] = useState<string | undefined>()
  const [refus, setRefus] = useState<string | null>(null)
  const [aConfirmer, setAConfirmer] = useState(false)
  const [envoi, setEnvoi] = useState(false)

  function verifier(e: FormEvent) {
    e.preventDefault()
    const propre = texte.trim()
    if (propre.length < 3) return setErreur(t('texteAction.saisissezAuMoins3Caracteres'))
    if (propre.length > max) return setErreur(t('texteAction.caracteresMaximum', { max }))
    setErreur(undefined)
    if (confirmation) setAConfirmer(true)
    else void envoyer()
  }

  async function envoyer() {
    setEnvoi(true)
    setRefus(null)
    try {
      onFait(await executer(texte.trim()))
      setTexte('')
    } catch (error) {
      setRefus(error instanceof ApiError ? error.message : t('texteAction.actionImpossibleReessayez'))
    } finally {
      setEnvoi(false)
      setAConfirmer(false)
    }
  }

  return (
    <form className="dop-subform" onSubmit={verifier} noValidate>
      <h3 style={{ marginTop: 0 }}>{titre}</h3>
      {refus && <Alert tone="danger">{refus}</Alert>}
      <Field label={libelle} help={aide} error={erreur}>
        <textarea className="ds-input dop-textarea" rows={4} maxLength={max} value={texte} onChange={(e) => setTexte(e.target.value)} />
      </Field>
      <div className="ds-actions">
        <Button type="submit" disabled={envoi}>
          {envoi ? t('texteAction.envoi') : bouton}
        </Button>
      </div>
      {confirmation && (
        <Modal
          open={aConfirmer}
          onClose={() => setAConfirmer(false)}
          title={titre}
          footer={
            <>
              <Button variant="secondary" onClick={() => setAConfirmer(false)} disabled={envoi}>
                {t('texteAction.annuler')}
              </Button>
              <Button onClick={() => void envoyer()} disabled={envoi}>
                {envoi ? t('texteAction.envoi') : t('texteAction.confirmer')}
              </Button>
            </>
          }
        >
          <p>{confirmation}</p>
        </Modal>
      )}
    </form>
  )
}
