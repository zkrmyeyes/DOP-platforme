import { useEffect, useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import type { RessourceSection } from '../../api/endpoints'
import { ApiError } from '../../api/errors'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Alert, Button, Field, Input, Select, Table } from '../../design-system'
import { montant } from '../../utils/fichiers'
import { riche, texte, useT } from '../../i18n'
import type { Cle, Traduire } from '../../i18n'

// Section « liste d'éléments » du formulaire de déclaration (S44) : biens immobiliers, biens mobiliers, revenus,
// conjoint et enfants. Chaque élément est enregistré sur le serveur dès sa validation : le brouillon se reprend
// plus tard là où il en était.

// Les libellés sont des clés du catalogue de traductions (S85), traduites à l'affichage.
export type Champ =
  | { nom: string; libelle: Cle; type: 'texte'; max: number; aide?: Cle }
  | { nom: string; libelle: Cle; type: 'montant'; aide?: Cle }
  | { nom: string; libelle: Cle; type: 'date-passee'; aide?: Cle }
  | { nom: string; libelle: Cle; type: 'choix'; options: Record<string, Cle> }

export type Valeurs = Record<string, string>

export interface ConfigSection<T extends { id: number }, D> {
  /** Paragraphe d'introduction de la section. */
  intro: Cle
  /** « un bien immobilier » : utilisé dans les boutons et les messages. */
  element: Cle
  /** « Aucun bien immobilier déclaré » : légende du tableau vide. */
  aucun: Cle
  ressource: RessourceSection<T, D>
  champs: Champ[]
  colonnes: { titre: Cle; valeur: (e: T, t: Traduire) => ReactNode }[]
  versDonnees: (v: Valeurs) => D
  depuisElement: (e: T) => Valeurs
  libelleTotal?: Cle
}

const NOMBRE = /^\d+([.,]\d{1,2})?$/

/** Montant ou superficie saisi en français (virgule acceptée) -> nombre ; NaN si invalide. */
export function nombre(texte: string): number {
  const propre = texte.replace(/\s/g, '')
  return NOMBRE.test(propre) ? Number(propre.replace(',', '.')) : Number.NaN
}

/** Erreurs de saisie par champ ; t traduit les messages (par défaut : langue affichée). */
export function valider(champs: Champ[], valeurs: Valeurs, t: Traduire = texte): Record<string, string> {
  const erreurs: Record<string, string> = {}
  for (const champ of champs) {
    const valeur = (valeurs[champ.nom] ?? '').trim()
    if (!valeur) {
      erreurs[champ.nom] = t('sectionElements.champObligatoire')
      continue
    }
    if (champ.type === 'texte' && valeur.length > champ.max)
      erreurs[champ.nom] = t('sectionElements.caracteresMaximum', { max: champ.max })
    if (champ.type === 'montant') {
      const n = nombre(valeur)
      if (Number.isNaN(n)) erreurs[champ.nom] = t('sectionElements.nombreInvalide')
      else if (n <= 0) erreurs[champ.nom] = t('sectionElements.valeurPositive')
    }
    if (champ.type === 'date-passee') {
      const date = new Date(`${valeur}T00:00:00`)
      if (Number.isNaN(date.getTime())) erreurs[champ.nom] = t('sectionElements.dateInvalide')
      else if (date >= new Date(new Date().toDateString())) erreurs[champ.nom] = t('sectionElements.datePassee')
    }
    if (champ.type === 'choix' && !(valeur in champ.options)) erreurs[champ.nom] = t('sectionElements.choixListe')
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
  const t = useT()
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
    const suivantes = valider(config.champs, valeurs, t)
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
      setErreurServeur(error instanceof ApiError ? error.message : t('sectionElements.enregistrementImpossibleReessayez'))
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
      setErreurServeur(error instanceof ApiError ? error.message : t('sectionElements.suppressionImpossibleReessayez'))
    }
  }

  return (
    <>
      <div className="dop-intro">
        <p>{t(config.intro)}</p>
      </div>
      {erreurServeur && <Alert tone="danger">{erreurServeur}</Alert>}
      <Chargement etat={liste} recharger={liste.recharger}>
        {({ elements, total }) => (
          <>
            <Table caption={elements.length === 0 ? t(config.aucun) : t('sectionElements.elementS', { nombre: elements.length })}>
              <thead>
                <tr>
                  {config.colonnes.map((c) => (
                    <th key={c.titre} scope="col">
                      {t(c.titre)}
                    </th>
                  ))}
                  {!lectureSeule && <th scope="col">{t('sectionElements.actions')}</th>}
                </tr>
              </thead>
              <tbody>
                {elements.map((e) => (
                  <tr key={e.id}>
                    {config.colonnes.map((c) => (
                      <td key={c.titre}>{c.valeur(e, t)}</td>
                    ))}
                    {!lectureSeule && (
                      <td>
                        {aSupprimer === e.id ? (
                          <span className="dop-inline-actions">
                            <span>{t('sectionElements.supprimer')}</span>
                            <Button variant="danger" onClick={() => supprimer(e.id)}>
                              {t('sectionElements.ouiSupprimer')}
                            </Button>
                            <Button variant="secondary" onClick={() => setASupprimer(null)}>
                              {t('sectionElements.non')}
                            </Button>
                          </span>
                        ) : (
                          <span className="dop-inline-actions">
                            <Button variant="secondary" onClick={() => ouvrir({ mode: 'modification', id: e.id }, config.depuisElement(e))}>
                              {t('sectionElements.modifier')}
                            </Button>
                            <Button variant="secondary" onClick={() => setASupprimer(e.id)}>
                              {t('sectionElements.supprimer2')}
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
                {riche(t('sectionElements.total', { libelle: t(config.libelleTotal), montant: montant(total) }), [
                  (c) => <strong>{c}</strong>,
                ])}
              </p>
            )}
          </>
        )}
      </Chargement>

      {!lectureSeule && edition === null && (
        <div className="ds-actions">
          <Button variant="secondary" onClick={() => ouvrir({ mode: 'ajout' })}>
            {t('sectionElements.ajouter', { element: t(config.element) })}
          </Button>
        </div>
      )}

      {!lectureSeule && edition !== null && (
        <form className="dop-subform" onSubmit={enregistrer} noValidate>
          <h3>{edition.mode === 'ajout' ? t('sectionElements.ajouter', { element: t(config.element) }) : t('sectionElements.modifier2', { element: t(config.element) })}</h3>
          {config.champs.map((champ) => (
            <Field
              key={champ.nom}
              label={t(champ.libelle)}
              help={'aide' in champ && champ.aide ? t(champ.aide) : undefined}
              error={erreurs[champ.nom]}
            >
              {champ.type === 'choix' ? (
                <Select value={valeurs[champ.nom] ?? ''} onChange={(ev) => setValeurs({ ...valeurs, [champ.nom]: ev.target.value })}>
                  <option value="">{t('sectionElements.choisir')}</option>
                  {Object.entries(champ.options).map(([code, libelle]) => (
                    <option key={code} value={code}>
                      {t(libelle)}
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
              {envoi ? t('sectionElements.enregistrement') : t('sectionElements.enregistrer')}
            </Button>
            <Button variant="secondary" onClick={() => ouvrir(null)}>
              {t('sectionElements.annuler')}
            </Button>
          </div>
        </form>
      )}
    </>
  )
}
