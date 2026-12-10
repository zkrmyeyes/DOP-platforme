import { useState } from 'react'
import type { FormEvent } from 'react'
import { importerListe } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import type { ErreurLigneCsv, ImportResultResponse } from '../../api/types'
import { Alert, Button, Card, Field, Table } from '../../design-system'
import { enregistrerFichier } from '../../utils/fichiers'
import { riche, useT } from '../../i18n'

export const COLONNES_CSV = ['cin', 'nom', 'prenom', 'email', 'fonction', 'organisme', 'date_entree_fonction', 'categorie', 'ressort']
const EXEMPLE = 'AB123456;Alaoui;Sara;sara.alaoui@exemple.ma;Chef de service;Ministère X;15/03/2026;FONCTIONNAIRE_ETAT;CRC_RABAT'
const TAILLE_MAX = 2 * 1024 * 1024

/** Nom de colonne du CSV pour un champ signalé par le serveur. */
function colonne(champ: string): string {
  return champ === 'dateEntreeFonction' ? 'date_entree_fonction' : champ
}

// S47 (et S11) : import d'une liste CSV ; un fichier refusé affiche chaque erreur avec sa ligne et sa colonne.
export function ImportListe({ onImporte }: { onImporte: (r: ImportResultResponse) => void }) {
  const t = useT()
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
    if (!fichier) return setErreurFichier(t('importListe.choisissezUnFichierCsv'))
    if (!/\.csv$/i.test(fichier.name)) return setErreurFichier(t('importListe.leFichierDoitEtreAuFormat'))
    if (fichier.size > TAILLE_MAX) return setErreurFichier(t('importListe.leFichierDepasse2Mo'))
    setErreurFichier(undefined)
    setEnvoi(true)
    try {
      const resultat = await importerListe(fichier)
      setSucces(resultat)
      onImporte(resultat)
    } catch (error) {
      const corps = error instanceof ApiError ? (error.body as { details?: ErreurLigneCsv[] } | null) : null
      setRefus({
        message: error instanceof ApiError ? error.message : t('importListe.importImpossibleReessayez'),
        lignes: corps?.details ?? [],
      })
    } finally {
      setEnvoi(false)
    }
  }

  return (
    <Card>
      <h2 style={{ marginTop: 0 }}>{t('importListe.importerUneListe')}</h2>
      <p>
        {riche(t('importListe.fichierCsvSeparateurOuUneLigne', { COLONNES_CSV: COLONNES_CSV.join(', ') }), [(c) => <code>{c}</code>])}
      </p>
      <p>
        <Button variant="secondary" onClick={telechargerModele}>
          {t('importListe.telechargerUnModele')}
        </Button>
      </p>
      <form onSubmit={(e) => void importer(e)} noValidate>
        <Field label={t('importListe.fichierCsv')} error={erreurFichier}>
          <input className="ds-input dop-file" type="file" accept=".csv,text/csv" onChange={(e) => setFichier(e.target.files?.[0] ?? null)} />
        </Field>
        <div className="ds-actions">
          <Button type="submit" disabled={envoi}>
            {envoi ? t('importListe.importEnCours') : t('importListe.importer')}
          </Button>
        </div>
      </form>
      {succes && (
        <Alert tone="success" title={t('importListe.listeImportee')}>
          {t('importListe.ligneSAssujettiSAjouteS', { totalLignes: succes.totalLignes, crees: succes.crees, misAJour: succes.misAJour })}
        </Alert>
      )}
      {refus && (
        <Alert tone="danger" title={t('importListe.fichierRefuseAucuneLigneImportee')}>
          <p style={{ marginTop: 0 }}>
            {refus.lignes.length > 0 ? t('importListe.erreurSACorrigerDansLe', { nombre: refus.lignes.length }) : refus.message}
          </p>
          {refus.lignes.length > 0 && (
            <Table caption={t('importListe.erreursDuFichier')}>
              <thead>
                <tr>
                  <th scope="col">{t('importListe.ligne')}</th>
                  <th scope="col">{t('importListe.colonne')}</th>
                  <th scope="col">{t('importListe.erreur')}</th>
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
