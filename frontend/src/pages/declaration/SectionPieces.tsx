import { useState } from 'react'
import type { ChangeEvent } from 'react'
import { deposerPieces, listerPieces, supprimerPiece, telechargerPiece } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Alert, Button, Field, Table } from '../../design-system'
import { formatDateHeure } from '../../format'
import { enregistrerFichier, tailleLisible } from '../../utils/fichiers'
import { texte, useT } from '../../i18n'
import type { Traduire } from '../../i18n'

// S45 : pièces justificatives envoyées depuis le formulaire (document-service : chiffrées au repos, S23).
// Mêmes règles que le serveur, vérifiées avant l'envoi pour un message immédiat ; le serveur reste juge
// (il reconnaît le type par le contenu du fichier, pas par son extension).
export const TAILLE_MAX = 5 * 1024 * 1024
const TYPES_ACCEPTES = ['application/pdf', 'image/png', 'image/jpeg']
const EXTENSIONS = /\.(pdf|png|jpe?g)$/i

/** Premier fichier refusé, avec la raison ; t traduit le message (par défaut : langue affichée). */
export function verifierFichiers(fichiers: File[], t: Traduire = texte): string | null {
  for (const f of fichiers) {
    if (!TYPES_ACCEPTES.includes(f.type) && !EXTENSIONS.test(f.name)) return t('sectionPieces.typeRefuse', { nom: f.name })
    if (f.size > TAILLE_MAX) return t('sectionPieces.tropGros', { nom: f.name, taille: tailleLisible(f.size) })
    if (f.size === 0) return t('sectionPieces.vide', { nom: f.name })
  }
  return null
}

export function SectionPieces({ declarationId, lectureSeule }: { declarationId: number; lectureSeule: boolean }) {
  const t = useT()
  const pieces = useApi(() => listerPieces(declarationId), [declarationId])
  const [message, setMessage] = useState<{ ton: 'success' | 'danger'; texte: string } | null>(null)
  const [envoi, setEnvoi] = useState(false)
  const [aSupprimer, setASupprimer] = useState<string | null>(null)

  async function envoyer(event: ChangeEvent<HTMLInputElement>) {
    const fichiers = Array.from(event.target.files ?? [])
    if (fichiers.length === 0) return
    const probleme = verifierFichiers(fichiers, t)
    if (probleme) {
      setMessage({ ton: 'danger', texte: probleme })
      event.target.value = ''
      return
    }
    setEnvoi(true)
    setMessage(null)
    try {
      const deposees = await deposerPieces(declarationId, fichiers)
      setMessage({ ton: 'success', texte: t('sectionPieces.pieceSAjouteeS', { nombre: deposees.length }) })
      pieces.recharger()
    } catch (error) {
      setMessage({ ton: 'danger', texte: error instanceof ApiError ? error.message : t('sectionPieces.envoiImpossibleReessayez') })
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
      setMessage({ ton: 'danger', texte: error instanceof ApiError ? error.message : t('sectionPieces.telechargementImpossible') })
    }
  }

  async function supprimer(pieceId: string) {
    try {
      await supprimerPiece(declarationId, pieceId)
      setASupprimer(null)
      pieces.recharger()
    } catch (error) {
      setMessage({ ton: 'danger', texte: error instanceof ApiError ? error.message : t('sectionPieces.suppressionImpossible') })
    }
  }

  return (
    <>
      <p>
        {t('sectionPieces.joignezLesJustificatifsUtilesActes')}
      </p>
      {message && <Alert tone={message.ton}>{message.texte}</Alert>}
      {!lectureSeule && (
        <Field label={t('sectionPieces.ajouterDesPieces')} help={envoi ? t('sectionPieces.envoiEnCours') : t('sectionPieces.vousPouvezChoisirPlusieursFichiersA')}>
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
          <Table caption={liste.length === 0 ? t('sectionPieces.aucunePieceJointe') : t('sectionPieces.pieceSJointeS', { nombre: liste.length })}>
            <thead>
              <tr>
                <th scope="col">{t('sectionPieces.fichier')}</th>
                <th scope="col">{t('sectionPieces.taille')}</th>
                <th scope="col">{t('sectionPieces.ajouteeLe')}</th>
                <th scope="col">{t('sectionPieces.actions')}</th>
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
                        {t('sectionPieces.telecharger')}
                      </Button>
                      {!lectureSeule &&
                        (aSupprimer === p.id ? (
                          <>
                            <Button variant="danger" onClick={() => void supprimer(p.id)}>
                              {t('sectionPieces.ouiSupprimer')}
                            </Button>
                            <Button variant="secondary" onClick={() => setASupprimer(null)}>
                              {t('sectionPieces.non')}
                            </Button>
                          </>
                        ) : (
                          <Button variant="secondary" onClick={() => setASupprimer(p.id)}>
                            {t('sectionPieces.supprimer')}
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
