import { useState } from 'react'
import { historiqueImports, validerListe } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { ImportResultResponse } from '../../api/types'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Alert, Button, Modal, StatusBadge, Table } from '../../design-system'
import { formatDateHeure } from '../../format'
import { useT } from '../../i18n'

// S70 : listes importées (brouillon ou validée) ; la validation est définitive et demande une confirmation.
export function HistoriqueListes({ version, onValidee }: { version: number; onValidee: () => void }) {
  const t = useT()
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
      setErreur(error instanceof ApiError ? error.message : t('historiqueListes.validationImpossibleReessayez'))
    } finally {
      setEnvoi(false)
      setAValider(null)
    }
  }

  return (
    <>
      {erreur && <Alert tone="danger">{erreur}</Alert>}
      <Chargement etat={imports} recharger={imports.recharger} libelle={t('historiqueListes.chargementDesListes')}>
        {(liste) =>
          liste.length === 0 ? (
            <p>{t('historiqueListes.aucuneListeImporteePourLeMoment')}</p>
          ) : (
            <Table caption={t('historiqueListes.listeSImporteeS', { nombre: liste.length })}>
              <thead>
                <tr>
                  <th scope="col">{t('historiqueListes.importeeLe')}</th>
                  <th scope="col">{t('historiqueListes.source')}</th>
                  <th scope="col">{t('historiqueListes.lignes')}</th>
                  <th scope="col">{t('historiqueListes.statut')}</th>
                  <th scope="col">
                    <span className="ds-visually-hidden">{t('historiqueListes.action')}</span>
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
                      {t('historiqueListes.ajoutSMiseSAJour', { totalLignes: l.totalLignes, crees: l.crees, misAJour: l.misAJour })}
                    </td>
                    <td>
                      {l.statut === 'VALIDEE' ? (
                        <>
                          <StatusBadge tone="success">{t('historiqueListes.validee')}</StatusBadge>
                          <div className="dop-muted">
                            {t('historiqueListes.lePar', { valideeLe: formatDateHeure(l.valideeLe) })} {l.valideePar}
                          </div>
                        </>
                      ) : (
                        <StatusBadge tone="warning">{t('historiqueListes.brouillon')}</StatusBadge>
                      )}
                    </td>
                    <td>
                      {l.statut === 'BROUILLON' && (
                        <Button variant="secondary" onClick={() => setAValider(l)}>
                          {t('historiqueListes.valider')}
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
        title={t('historiqueListes.validerLaListe')}
        footer={
          <>
            <Button variant="secondary" onClick={() => setAValider(null)} disabled={envoi}>
              {t('historiqueListes.annuler')}
            </Button>
            <Button onClick={() => void valider()} disabled={envoi}>
              {envoi ? t('historiqueListes.validation') : t('historiqueListes.confirmerLaValidation')}
            </Button>
          </>
        }
      >
        <p>
          {t('historiqueListes.laValidationEstDefinitiveLesAssujettis')}
        </p>
      </Modal>
    </>
  )
}
