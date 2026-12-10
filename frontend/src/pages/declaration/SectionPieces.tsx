import { useState } from 'react'
import type { ChangeEvent } from 'react'
import { deposerPieces, listerPieces, supprimerPiece, telechargerPiece } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Alert, Button, Field, Table } from '../../design-system'
import { formatDateHeure } from '../../format'
import { enregistrerFichier, tailleLisible } from '../../utils/fichiers'

// S45 : pièces justificatives envoyées depuis le formulaire (document-service : chiffrées au repos, S23).
// Mêmes règles que le serveur, vérifiées avant l'envoi pour un message immédiat ; le serveur reste juge
// (il reconnaît le type par le contenu du fichier, pas par son extension).
export const TAILLE_MAX = 5 * 1024 * 1024
const TYPES_ACCEPTES = ['application/pdf', 'image/png', 'image/jpeg']
const EXTENSIONS = /\.(pdf|png|jpe?g)$/i

export function verifierFichiers(fichiers: File[]): string | null {
  for (const f of fichiers) {
    if (!TYPES_ACCEPTES.includes(f.type) && !EXTENSIONS.test(f.name))
      return `« ${f.name} » : seuls les fichiers PDF, PNG et JPEG sont acceptés.`
    if (f.size > TAILLE_MAX) return `« ${f.name} » dépasse 5 Mo (${tailleLisible(f.size)}).`
    if (f.size === 0) return `« ${f.name} » est vide.`
  }
  return null
}

export function SectionPieces({ declarationId, lectureSeule }: { declarationId: number; lectureSeule: boolean }) {
  const pieces = useApi(() => listerPieces(declarationId), [declarationId])
  const [message, setMessage] = useState<{ ton: 'success' | 'danger'; texte: string } | null>(null)
  const [envoi, setEnvoi] = useState(false)
  const [aSupprimer, setASupprimer] = useState<string | null>(null)

  async function envoyer(event: ChangeEvent<HTMLInputElement>) {
    const fichiers = Array.from(event.target.files ?? [])
    if (fichiers.length === 0) return
    const probleme = verifierFichiers(fichiers)
    if (probleme) {
      setMessage({ ton: 'danger', texte: probleme })
      event.target.value = ''
      return
    }
    setEnvoi(true)
    setMessage(null)
    try {
      const deposees = await deposerPieces(declarationId, fichiers)
      setMessage({ ton: 'success', texte: `${deposees.length} pièce(s) ajoutée(s).` })
      pieces.recharger()
    } catch (error) {
      setMessage({ ton: 'danger', texte: error instanceof ApiError ? error.message : 'Envoi impossible. Réessayez.' })
    } finally {
      setEnvoi(false)
      event.target.value = ''
    }
  }

  async function telecharger(pieceId: string, nom: string) {
    try {
      const { blob, filename } = await telechargerPiece(declarationId, pieceId)
      enregistrerFichier(blob, filename ?? nom)
    } catch (error) {
      setMessage({ ton: 'danger', texte: error instanceof ApiError ? error.message : 'Téléchargement impossible.' })
    }
  }

  async function supprimer(pieceId: string) {
    try {
      await supprimerPiece(declarationId, pieceId)
      setASupprimer(null)
      pieces.recharger()
    } catch (error) {
      setMessage({ ton: 'danger', texte: error instanceof ApiError ? error.message : 'Suppression impossible.' })
    }
  }

  return (
    <>
      <p>
        Joignez les justificatifs utiles (actes, relevés, attestations) : PDF, PNG ou JPEG, 5 Mo maximum par fichier,
        20 pièces au plus. Ils sont chiffrés dès leur réception.
      </p>
      {message && <Alert tone={message.ton}>{message.texte}</Alert>}
      {!lectureSeule && (
        <Field label="Ajouter des pièces" help={envoi ? 'Envoi en cours…' : 'Vous pouvez choisir plusieurs fichiers à la fois.'}>
          <input
            className="ds-input dop-file"
            type="file"
            multiple
            accept=".pdf,.png,.jpg,.jpeg,application/pdf,image/png,image/jpeg"
            disabled={envoi}
            onChange={(e) => void envoyer(e)}
          />
        </Field>
      )}
      <Chargement etat={pieces} recharger={pieces.recharger}>
        {(liste) => (
          <Table caption={liste.length === 0 ? 'Aucune pièce jointe' : `${liste.length} pièce(s) jointe(s)`}>
            <thead>
              <tr>
                <th scope="col">Fichier</th>
                <th scope="col">Taille</th>
                <th scope="col">Ajoutée le</th>
                <th scope="col">Actions</th>
              </tr>
            </thead>
            <tbody>
              {liste.map((p) => (
                <tr key={p.id}>
                  <td>{p.nomFichier}</td>
                  <td>{tailleLisible(p.taille)}</td>
                  <td>{formatDateHeure(p.deposeeLe)}</td>
                  <td>
                    <span className="dop-inline-actions">
                      <Button variant="secondary" onClick={() => void telecharger(p.id, p.nomFichier)}>
                        Télécharger
                      </Button>
                      {!lectureSeule &&
                        (aSupprimer === p.id ? (
                          <>
                            <Button variant="danger" onClick={() => void supprimer(p.id)}>
                              Oui, supprimer
                            </Button>
                            <Button variant="secondary" onClick={() => setASupprimer(null)}>
                              Non
                            </Button>
                          </>
                        ) : (
                          <Button variant="secondary" onClick={() => setASupprimer(p.id)}>
                            Supprimer
                          </Button>
                        ))}
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          </Table>
        )}
      </Chargement>
    </>
  )
}
