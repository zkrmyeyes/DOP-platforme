import { useEffect, useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import type { RessourceSection } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Alert, Button, Field, Input, Select, Table } from '../../design-system'
import { montant } from '../../utils/fichiers'

// Section « liste d'éléments » du formulaire de déclaration (S44) : biens immobiliers, biens mobiliers, revenus,
// conjoint et enfants. Chaque élément est enregistré sur le serveur dès sa validation : le brouillon se reprend
// plus tard là où il en était.

export type Champ =
  | { nom: string; libelle: string; type: 'texte'; max: number; aide?: string }
  | { nom: string; libelle: string; type: 'montant'; aide?: string }
  | { nom: string; libelle: string; type: 'date-passee'; aide?: string }
  | { nom: string; libelle: string; type: 'choix'; options: Record<string, string> }

export type Valeurs = Record<string, string>

export interface ConfigSection<T extends { id: number }, D> {
  intro: ReactNode
  /** « un bien immobilier » : utilisé dans les boutons et les messages. */
  element: string
  /** « Aucun bien immobilier déclaré » : légende du tableau vide. */
  aucun: string
  ressource: RessourceSection<T, D>
  champs: Champ[]
  colonnes: { titre: string; valeur: (e: T) => ReactNode }[]
  versDonnees: (v: Valeurs) => D
  depuisElement: (e: T) => Valeurs
  libelleTotal?: string
}

const NOMBRE = /^\d+([.,]\d{1,2})?$/

/** Montant ou superficie saisi en français (virgule acceptée) -> nombre ; NaN si invalide. */
export function nombre(texte: string): number {
  const propre = texte.replace(/\s/g, '')
  return NOMBRE.test(propre) ? Number(propre.replace(',', '.')) : Number.NaN
}

export function valider(champs: Champ[], valeurs: Valeurs): Record<string, string> {
  const erreurs: Record<string, string> = {}
  for (const champ of champs) {
    const valeur = (valeurs[champ.nom] ?? '').trim()
    if (!valeur) {
      erreurs[champ.nom] = 'Ce champ est obligatoire.'
      continue
    }
    if (champ.type === 'texte' && valeur.length > champ.max)
      erreurs[champ.nom] = `${champ.max} caractères maximum.`
    if (champ.type === 'montant') {
      const n = nombre(valeur)
      if (Number.isNaN(n)) erreurs[champ.nom] = 'Saisissez un nombre (2 décimales au plus), par exemple 1250000 ou 85,50.'
      else if (n <= 0) erreurs[champ.nom] = 'La valeur doit être supérieure à 0.'
    }
    if (champ.type === 'date-passee') {
      const date = new Date(`${valeur}T00:00:00`)
      if (Number.isNaN(date.getTime())) erreurs[champ.nom] = 'Date invalide.'
      else if (date >= new Date(new Date().toDateString())) erreurs[champ.nom] = 'La date doit être dans le passé.'
    }
    if (champ.type === 'choix' && !(valeur in champ.options)) erreurs[champ.nom] = 'Choisissez une valeur dans la liste.'
  }
  return erreurs
}

type Edition = { mode: 'ajout' } | { mode: 'modification'; id: number } | null

export function SectionElements<T extends { id: number }, D>({
  config,
  declarationId,
  lectureSeule,
  onSaisieEnCours,
}: {
  config: ConfigSection<T, D>
  declarationId: number
  lectureSeule: boolean
  /** Prévient le formulaire qu'un élément est en cours de saisie (pas encore enregistré). */
  onSaisieEnCours: (enCours: boolean) => void
}) {
  const liste = useApi(() => config.ressource.lister(declarationId), [declarationId])
  const [edition, setEdition] = useState<Edition>(null)
  const [valeurs, setValeurs] = useState<Valeurs>({})
  const [erreurs, setErreurs] = useState<Record<string, string>>({})
  const [erreurServeur, setErreurServeur] = useState<string | null>(null)
  const [envoi, setEnvoi] = useState(false)
  const [aSupprimer, setASupprimer] = useState<number | null>(null)

  const saisieEnCours = edition !== null && Object.values(valeurs).some((v) => v.trim() !== '')
  useEffect(() => onSaisieEnCours(saisieEnCours), [saisieEnCours, onSaisieEnCours])

  function ouvrir(nouvelle: Edition, initiales: Valeurs = {}) {
    setEdition(nouvelle)
    setValeurs(initiales)
    setErreurs({})
    setErreurServeur(null)
  }

  async function enregistrer(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!edition) return
    const suivantes = valider(config.champs, valeurs)
    setErreurs(suivantes)
    if (Object.keys(suivantes).length > 0) return
    setEnvoi(true)
    setErreurServeur(null)
    try {
      const donnees = config.versDonnees(valeurs)
      if (edition.mode === 'ajout') await config.ressource.ajouter(declarationId, donnees)
      else await config.ressource.modifier(declarationId, edition.id, donnees)
      ouvrir(null)
      liste.recharger()
    } catch (error) {
      setErreurServeur(error instanceof ApiError ? error.message : 'Enregistrement impossible. Réessayez.')
    } finally {
      setEnvoi(false)
    }
  }

  async function supprimer(id: number) {
    setErreurServeur(null)
    try {
      await config.ressource.supprimer(declarationId, id)
      setASupprimer(null)
      liste.recharger()
    } catch (error) {
      setErreurServeur(error instanceof ApiError ? error.message : 'Suppression impossible. Réessayez.')
    }
  }

  return (
    <>
      <div className="dop-intro">{config.intro}</div>
      {erreurServeur && <Alert tone="danger">{erreurServeur}</Alert>}
      <Chargement etat={liste} recharger={liste.recharger}>
        {({ elements, total }) => (
          <>
            <Table caption={elements.length === 0 ? config.aucun : `${elements.length} élément(s)`}>
              <thead>
                <tr>
                  {config.colonnes.map((c) => (
                    <th key={c.titre} scope="col">
                      {c.titre}
                    </th>
                  ))}
                  {!lectureSeule && <th scope="col">Actions</th>}
                </tr>
              </thead>
              <tbody>
                {elements.map((e) => (
                  <tr key={e.id}>
                    {config.colonnes.map((c) => (
                      <td key={c.titre}>{c.valeur(e)}</td>
                    ))}
                    {!lectureSeule && (
                      <td>
                        {aSupprimer === e.id ? (
                          <span className="dop-inline-actions">
                            <span>Supprimer ?</span>
                            <Button variant="danger" onClick={() => supprimer(e.id)}>
                              Oui, supprimer
                            </Button>
                            <Button variant="secondary" onClick={() => setASupprimer(null)}>
                              Non
                            </Button>
                          </span>
                        ) : (
                          <span className="dop-inline-actions">
                            <Button variant="secondary" onClick={() => ouvrir({ mode: 'modification', id: e.id }, config.depuisElement(e))}>
                              Modifier
                            </Button>
                            <Button variant="secondary" onClick={() => setASupprimer(e.id)}>
                              Supprimer
                            </Button>
                          </span>
                        )}
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </Table>
            {total !== undefined && config.libelleTotal && (
              <p>
                <strong>{config.libelleTotal} :</strong> {montant(total)}
              </p>
            )}
          </>
        )}
      </Chargement>

      {!lectureSeule && edition === null && (
        <div className="ds-actions">
          <Button variant="secondary" onClick={() => ouvrir({ mode: 'ajout' })}>
            Ajouter {config.element}
          </Button>
        </div>
      )}

      {!lectureSeule && edition !== null && (
        <form className="dop-subform" onSubmit={enregistrer} noValidate>
          <h3>{edition.mode === 'ajout' ? `Ajouter ${config.element}` : `Modifier ${config.element}`}</h3>
          {config.champs.map((champ) => (
            <Field
              key={champ.nom}
              label={champ.libelle}
              help={'aide' in champ ? champ.aide : undefined}
              error={erreurs[champ.nom]}
            >
              {champ.type === 'choix' ? (
                <Select value={valeurs[champ.nom] ?? ''} onChange={(ev) => setValeurs({ ...valeurs, [champ.nom]: ev.target.value })}>
                  <option value="">Choisir…</option>
                  {Object.entries(champ.options).map(([code, libelle]) => (
                    <option key={code} value={code}>
                      {libelle}
                    </option>
                  ))}
                </Select>
              ) : (
                <Input
                  type={champ.type === 'date-passee' ? 'date' : 'text'}
                  inputMode={champ.type === 'montant' ? 'decimal' : undefined}
                  maxLength={champ.type === 'texte' ? champ.max : undefined}
                  value={valeurs[champ.nom] ?? ''}
                  onChange={(ev) => setValeurs({ ...valeurs, [champ.nom]: ev.target.value })}
                />
              )}
            </Field>
          ))}
          <div className="ds-actions">
            <Button type="submit" disabled={envoi}>
              {envoi ? 'Enregistrement…' : 'Enregistrer'}
            </Button>
            <Button variant="secondary" onClick={() => ouvrir(null)}>
              Annuler
            </Button>
          </div>
        </form>
      )}
    </>
  )
}
