import { useState } from 'react'
import type { FormEvent } from 'react'
import { importerListe } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { ErreurLigneCsv, ImportResultResponse } from '../../api/types'
import { Alert, Button, Card, Field, Table } from '../../design-system'
import { enregistrerFichier } from '../../utils/fichiers'

export const COLONNES_CSV = ['cin', 'nom', 'prenom', 'email', 'fonction', 'organisme', 'date_entree_fonction', 'categorie', 'ressort']
const EXEMPLE = 'AB123456;Alaoui;Sara;sara.alaoui@exemple.ma;Chef de service;Ministère X;15/03/2026;FONCTIONNAIRE_ETAT;CRC_RABAT'
const TAILLE_MAX = 2 * 1024 * 1024

/** Nom de colonne du CSV pour un champ signalé par le serveur. */
function colonne(champ: string): string {
  return champ === 'dateEntreeFonction' ? 'date_entree_fonction' : champ
}

// S47 (et S11) : import d'une liste CSV ; un fichier refusé affiche chaque erreur avec sa ligne et sa colonne.
export function ImportListe({ onImporte }: { onImporte: (r: ImportResultResponse) => void }) {
  const [fichier, setFichier] = useState<File | null>(null)
  const [erreurFichier, setErreurFichier] = useState<string | undefined>()
  const [refus, setRefus] = useState<{ message: string; lignes: ErreurLigneCsv[] } | null>(null)
  const [succes, setSucces] = useState<ImportResultResponse | null>(null)
  const [envoi, setEnvoi] = useState(false)

  function telechargerModele() {
    const contenu = `\uFEFF${COLONNES_CSV.join(';')}\n${EXEMPLE}\n`
    enregistrerFichier(new Blob([contenu], { type: 'text/csv;charset=utf-8' }), 'modele-assujettis.csv')
  }

  async function importer(e: FormEvent) {
    e.preventDefault()
    setSucces(null)
    setRefus(null)
    if (!fichier) return setErreurFichier('Choisissez un fichier CSV.')
    if (!/\.csv$/i.test(fichier.name)) return setErreurFichier('Le fichier doit être au format CSV (.csv).')
    if (fichier.size > TAILLE_MAX) return setErreurFichier('Le fichier dépasse 2 Mo.')
    setErreurFichier(undefined)
    setEnvoi(true)
    try {
      const resultat = await importerListe(fichier)
      setSucces(resultat)
      onImporte(resultat)
    } catch (error) {
      const corps = error instanceof ApiError ? (error.body as { details?: ErreurLigneCsv[] } | null) : null
      setRefus({
        message: error instanceof ApiError ? error.message : 'Import impossible. Réessayez.',
        lignes: corps?.details ?? [],
      })
    } finally {
      setEnvoi(false)
    }
  }

  return (
    <Card>
      <h2 style={{ marginTop: 0 }}>Importer une liste</h2>
      <p>
        Fichier CSV (séparateur « ; » ou « , »), une ligne d'en-tête puis un assujetti par ligne. Colonnes :{' '}
        <code>{COLONNES_CSV.join(', ')}</code>. Dates au format 15/03/2026 ou 2026-03-15. Une liste importée reste un
        brouillon jusqu'à sa validation.
      </p>
      <p>
        <Button variant="secondary" onClick={telechargerModele}>
          Télécharger un modèle
        </Button>
      </p>
      <form onSubmit={(e) => void importer(e)} noValidate>
        <Field label="Fichier CSV" error={erreurFichier}>
          <input className="ds-input dop-file" type="file" accept=".csv,text/csv" onChange={(e) => setFichier(e.target.files?.[0] ?? null)} />
        </Field>
        <div className="ds-actions">
          <Button type="submit" disabled={envoi}>
            {envoi ? 'Import en cours…' : 'Importer'}
          </Button>
        </div>
      </form>
      {succes && (
        <Alert tone="success" title="Liste importée">
          {succes.totalLignes} ligne(s) : {succes.crees} assujetti(s) ajouté(s), {succes.misAJour} mis à jour. La liste est en brouillon :
          validez-la ci-dessous pour ouvrir les dépôts.
        </Alert>
      )}
      {refus && (
        <Alert tone="danger" title="Fichier refusé, aucune ligne importée">
          <p style={{ marginTop: 0 }}>
            {refus.lignes.length > 0 ? `${refus.lignes.length} erreur(s) à corriger dans le fichier :` : refus.message}
          </p>
          {refus.lignes.length > 0 && (
            <Table caption="Erreurs du fichier">
              <thead>
                <tr>
                  <th scope="col">Ligne</th>
                  <th scope="col">Colonne</th>
                  <th scope="col">Erreur</th>
                </tr>
              </thead>
              <tbody>
                {refus.lignes.map((l, i) => (
                  <tr key={i}>
                    {/* ligne 1 du serveur = première ligne après l'en-tête, soit la ligne 2 dans un tableur */}
                    <td>{l.ligne + 1}</td>
                    <td>{colonne(l.champ)}</td>
                    <td>{l.message}</td>
                  </tr>
                ))}
              </tbody>
            </Table>
          )}
        </Alert>
      )}
    </Card>
  )
}
