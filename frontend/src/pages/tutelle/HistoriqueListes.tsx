import { useState } from 'react'
import { historiqueImports, validerListe } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { ImportResultResponse } from '../../api/types'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Alert, Button, Modal, StatusBadge, Table } from '../../design-system'
import { formatDateHeure } from '../../format'

// S70 : listes importées (brouillon ou validée) ; la validation est définitive et demande une confirmation.
export function HistoriqueListes({ version, onValidee }: { version: number; onValidee: () => void }) {
  const imports = useApi(historiqueImports, [version])
  const [aValider, setAValider] = useState<ImportResultResponse | null>(null)
  const [erreur, setErreur] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)

  async function valider() {
    if (!aValider) return
    setEnvoi(true)
    setErreur(null)
    try {
      await validerListe(aValider.importId)
      onValidee()
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : 'Validation impossible. Réessayez.')
    } finally {
      setEnvoi(false)
      setAValider(null)
    }
  }

  return (
    <>
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <Chargement etat={imports} recharger={imports.recharger} libelle="Chargement des listes…">
        {(liste) =>
          liste.length === 0 ? (
            <p>Aucune liste importée pour le moment.</p>
          ) : (
            <Table caption={`${liste.length} liste(s) importée(s)`}>
              <thead>
                <tr>
                  <th scope="col">Importée le</th>
                  <th scope="col">Source</th>
                  <th scope="col">Lignes</th>
                  <th scope="col">Statut</th>
                  <th scope="col">
                    <span className="ds-visually-hidden">Action</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {liste.map((l) => (
                  <tr key={l.importId}>
                    <td>
                      {formatDateHeure(l.importedAt)}
                      <div className="dop-muted">{l.importedBy}</div>
                    </td>
                    <td>{l.source.replace(/^CSV:/, '')}</td>
                    <td>
                      {l.totalLignes} ({l.crees} ajout(s), {l.misAJour} mise(s) à jour)
                    </td>
                    <td>
                      {l.statut === 'VALIDEE' ? (
                        <>
                          <StatusBadge tone="success">Validée</StatusBadge>
                          <div className="dop-muted">
                            le {formatDateHeure(l.valideeLe)} par {l.valideePar}
                          </div>
                        </>
                      ) : (
                        <StatusBadge tone="warning">Brouillon</StatusBadge>
                      )}
                    </td>
                    <td>
                      {l.statut === 'BROUILLON' && (
                        <Button variant="secondary" onClick={() => setAValider(l)}>
                          Valider
                        </Button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )
        }
      </Chargement>
      <Modal
        open={aValider !== null}
        onClose={() => setAValider(null)}
        title="Valider la liste"
        footer={
          <>
            <Button variant="secondary" onClick={() => setAValider(null)} disabled={envoi}>
              Annuler
            </Button>
            <Button onClick={() => void valider()} disabled={envoi}>
              {envoi ? 'Validation…' : 'Confirmer la validation'}
            </Button>
          </>
        }
      >
        <p>
          La validation est définitive : les assujettis de cette liste pourront déposer leur déclaration, et la liste ne
          reviendra plus en brouillon.
        </p>
      </Modal>
    </>
  )
}
