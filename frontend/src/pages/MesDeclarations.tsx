import { useState } from 'react'
import type { FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { creerDeclaration, mesDeclarations } from '../api/endpoints'
import { ApiError } from '../api/errors'
import type { DeclarationResponse, TypeDeclaration } from '../api/types'
import { useApi } from '../api/useApi'
import { Chargement } from '../components/Chargement'
import { Alert, Banner, Breadcrumb, Button, Card, Field, Input, Select, StatusBadge, Table } from '../design-system'
import { formatDate, formatDateHeure } from '../format'
import { STATUT_DECLARATION_LABELS, TYPE_LABELS } from './declaration/libelles'
import { useT } from '../i18n'

const TYPES = Object.keys(TYPE_LABELS) as TypeDeclaration[]

// Liste des déclarations du déclarant et création d'un brouillon (S44). Un brouillon se reprend à l'étape 1.
function MesDeclarations() {
  const t = useT()
  const liste = useApi(mesDeclarations)
  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('mesDeclarations.mesDeclarations') }]} />
      <Banner title={t('mesDeclarations.mesDeclarations')} subtitle={t('mesDeclarations.brouillonsEnCoursEtDeclarationsDeposees')} />
      <main className="ds-container">
        <NouvelleDeclaration />
        <h2>{t('mesDeclarations.historique')}</h2>
        <Chargement etat={liste} recharger={liste.recharger} libelle={t('mesDeclarations.chargementDeVosDeclarations')}>
          {(declarations) => <ListeDeclarations declarations={declarations} />}
        </Chargement>
      </main>
    </>
  )
}

function ListeDeclarations({ declarations }: { declarations: DeclarationResponse[] }) {
  const t = useT()
  if (declarations.length === 0) return <p>{t('mesDeclarations.vousNAvezEncoreAucuneDeclaration')}</p>
  return (
    <Table caption={t('mesDeclarations.vosDeclarations')}>
      <thead>
        <tr>
          <th scope="col">{t('mesDeclarations.type')}</th>
          <th scope="col">{t('mesDeclarations.annee')}</th>
          <th scope="col">{t('mesDeclarations.statut')}</th>
          <th scope="col">{t('mesDeclarations.derniereModification')}</th>
          <th scope="col">
            <span className="ds-visually-hidden">{t('mesDeclarations.action')}</span>
          </th>
        </tr>
      </thead>
      <tbody>
        {declarations.map((d) => (
          <tr key={d.id}>
            <td>{t(TYPE_LABELS[d.type])}</td>
            <td>{d.anneeReference ?? '—'}</td>
            <td>
              <StatusBadge tone={d.statut === 'SOUMISE' ? 'success' : 'warning'}>{t(STATUT_DECLARATION_LABELS[d.statut])}</StatusBadge>
              {d.numeroDepot && <div>{t('mesDeclarations.n', { numeroDepot: d.numeroDepot })}</div>}
            </td>
            <td>{d.soumiseLe ? t('mesDeclarations.deposeeLe', { soumiseLe: formatDate(d.soumiseLe) }) : formatDateHeure(d.derniereSauvegarde ?? d.createdAt)}</td>
            <td>
              <a href={`#/declarations/${d.id}`}>{d.statut === 'BROUILLON' ? t('mesDeclarations.reprendre') : t('mesDeclarations.consulter')}</a>
            </td>
          </tr>
        ))}
      </tbody>
    </Table>
  )
}

function NouvelleDeclaration() {
  const t = useT()
  const navigate = useNavigate()
  const [type, setType] = useState<TypeDeclaration>('INITIALE')
  const [dateCessation, setDateCessation] = useState('')
  const [erreur, setErreur] = useState<string | null>(null)
  const [erreurDate, setErreurDate] = useState<string | undefined>()
  const [envoi, setEnvoi] = useState(false)

  async function creer(e: FormEvent) {
    e.preventDefault()
    setErreur(null)
    if (type === 'CESSATION' && !dateCessation) {
      setErreurDate(t('mesDeclarations.laDateDeCessationDeFonctions'))
      return
    }
    setErreurDate(undefined)
    setEnvoi(true)
    try {
      const d = await creerDeclaration({ type, ...(type === 'CESSATION' ? { dateCessation } : {}) })
      navigate(`/declarations/${d.id}`)
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : t('mesDeclarations.creationImpossibleReessayez'))
      setEnvoi(false)
    }
  }

  return (
    <Card>
      <h2 style={{ marginTop: 0 }}>{t('mesDeclarations.nouvelleDeclaration')}</h2>
      <form onSubmit={(e) => void creer(e)} noValidate>
        {erreur && <Alert tone="danger">{erreur}</Alert>}
        <Field label={t('mesDeclarations.typeDeDeclaration')}>
          <Select value={type} onChange={(e) => setType(e.target.value as TypeDeclaration)}>
            {TYPES.map((typeDeclaration) => (
              <option key={typeDeclaration} value={typeDeclaration}>
                {t(TYPE_LABELS[typeDeclaration])}
              </option>
            ))}
          </Select>
        </Field>
        {type === 'CESSATION' && (
          <Field label={t('mesDeclarations.dateDeCessationDeFonctions')} error={erreurDate}>
            <Input type="date" value={dateCessation} onChange={(e) => setDateCessation(e.target.value)} />
          </Field>
        )}
        <div className="ds-actions">
          <Button type="submit" disabled={envoi}>
            {envoi ? t('mesDeclarations.creation') : t('mesDeclarations.commencerLaDeclaration')}
          </Button>
        </div>
      </form>
    </Card>
  )
}

export default MesDeclarations
