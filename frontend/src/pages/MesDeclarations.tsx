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

const TYPES = Object.keys(TYPE_LABELS) as TypeDeclaration[]

// Liste des déclarations du déclarant et création d'un brouillon (S44). Un brouillon se reprend à l'étape 1.
function MesDeclarations() {
  const liste = useApi(mesDeclarations)
  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: 'Mes déclarations' }]} />
      <Banner title="Mes déclarations" subtitle="Brouillons en cours et déclarations déposées" />
      <main className="ds-container">
        <NouvelleDeclaration />
        <h2>Historique</h2>
        <Chargement etat={liste} recharger={liste.recharger} libelle="Chargement de vos déclarations…">
          {(declarations) => <ListeDeclarations declarations={declarations} />}
        </Chargement>
      </main>
    </>
  )
}

function ListeDeclarations({ declarations }: { declarations: DeclarationResponse[] }) {
  if (declarations.length === 0) return <p>Vous n'avez encore aucune déclaration.</p>
  return (
    <Table caption="Vos déclarations">
      <thead>
        <tr>
          <th scope="col">Type</th>
          <th scope="col">Année</th>
          <th scope="col">Statut</th>
          <th scope="col">Dernière modification</th>
          <th scope="col">
            <span className="ds-visually-hidden">Action</span>
          </th>
        </tr>
      </thead>
      <tbody>
        {declarations.map((d) => (
          <tr key={d.id}>
            <td>{TYPE_LABELS[d.type]}</td>
            <td>{d.anneeReference ?? '—'}</td>
            <td>
              <StatusBadge tone={d.statut === 'SOUMISE' ? 'success' : 'warning'}>{STATUT_DECLARATION_LABELS[d.statut]}</StatusBadge>
              {d.numeroDepot && <div>n° {d.numeroDepot}</div>}
            </td>
            <td>{d.soumiseLe ? `Déposée le ${formatDate(d.soumiseLe)}` : formatDateHeure(d.derniereSauvegarde ?? d.createdAt)}</td>
            <td>
              <a href={`#/declarations/${d.id}`}>{d.statut === 'BROUILLON' ? 'Reprendre' : 'Consulter'}</a>
            </td>
          </tr>
        ))}
      </tbody>
    </Table>
  )
}

function NouvelleDeclaration() {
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
      setErreurDate('La date de cessation de fonctions est obligatoire.')
      return
    }
    setErreurDate(undefined)
    setEnvoi(true)
    try {
      const d = await creerDeclaration({ type, ...(type === 'CESSATION' ? { dateCessation } : {}) })
      navigate(`/declarations/${d.id}`)
    } catch (error) {
      setErreur(error instanceof ApiError ? error.message : 'Création impossible. Réessayez.')
      setEnvoi(false)
    }
  }

  return (
    <Card>
      <h2 style={{ marginTop: 0 }}>Nouvelle déclaration</h2>
      <form onSubmit={(e) => void creer(e)} noValidate>
        {erreur && <Alert tone="danger">{erreur}</Alert>}
        <Field label="Type de déclaration">
          <Select value={type} onChange={(e) => setType(e.target.value as TypeDeclaration)}>
            {TYPES.map((t) => (
              <option key={t} value={t}>
                {TYPE_LABELS[t]}
              </option>
            ))}
          </Select>
        </Field>
        {type === 'CESSATION' && (
          <Field label="Date de cessation de fonctions" error={erreurDate}>
            <Input type="date" value={dateCessation} onChange={(e) => setDateCessation(e.target.value)} />
          </Field>
        )}
        <div className="ds-actions">
          <Button type="submit" disabled={envoi}>
            {envoi ? 'Création…' : 'Commencer la déclaration'}
          </Button>
        </div>
      </form>
    </Card>
  )
}

export default MesDeclarations
