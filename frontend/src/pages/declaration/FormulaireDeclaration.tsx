import { useCallback, useRef, useState } from 'react'
import { useParams } from 'react-router'
import { lireDeclaration } from '../../api/endpoints'
import type { DeclarationResponse } from '../../api/types'
import { useApi } from '../../api/useApi'
import { Chargement } from '../../components/Chargement'
import { Alert, Banner, Breadcrumb, Button, Card } from '../../design-system'
import { STATUT_DECLARATION_LABELS, TYPE_LABELS } from './libelles'
import { SectionElements } from './SectionElements'
import { SectionGenerale } from './SectionGenerale'
import type { Garde } from './SectionGenerale'
import { SectionPieces } from './SectionPieces'
import { SectionSoumission } from './SectionSoumission'
import { SECTION_FAMILLE, SECTION_IMMOBILIERS, SECTION_MOBILIERS, SECTION_REVENUS } from './sections'

// Formulaire de déclaration en plusieurs étapes (S44, S45). Chaque étape enregistre ses données sur le serveur :
// le brouillon se reprend plus tard depuis « Mes déclarations ». On ne passe à l'étape suivante qu'avec les champs
// obligatoires remplis et aucun élément laissé en cours de saisie.
export const ETAPES = [
  'Informations générales',
  'Biens immobiliers',
  'Biens mobiliers',
  'Revenus',
  'Conjoint et enfants',
  'Pièces justificatives',
  'Vérification et soumission',
] as const

const SAISIE_EN_COURS = "Enregistrez ou annulez l'élément en cours de saisie avant de changer d'étape."

function FormulaireDeclaration() {
  const id = Number(useParams().id)
  const chargement = useApi(() => lireDeclaration(id), [id])
  return (
    <>
      <Breadcrumb
        items={[
          { label: 'Accueil', href: '#/' },
          { label: 'Mes déclarations', href: '#/declarations' },
          { label: 'Déclaration' },
        ]}
      />
      <Chargement etat={chargement} recharger={chargement.recharger} libelle="Chargement de la déclaration…">
        {(declaration) => <Etapes initiale={declaration} />}
      </Chargement>
    </>
  )
}

function Etapes({ initiale }: { initiale: DeclarationResponse }) {
  const [declaration, setDeclaration] = useState(initiale)
  const [etape, setEtape] = useState(0)
  const [alerte, setAlerte] = useState<string | null>(null)
  const [saisieEnCours, setSaisieEnCours] = useState(false)
  const gardeRef = useRef<Garde>(async () => true)
  const titre = useRef<HTMLHeadingElement>(null)
  const lectureSeule = declaration.statut === 'SOUMISE'

  const signalerSaisie = useCallback((enCours: boolean) => setSaisieEnCours(enCours), [])

  async function allerA(cible: number) {
    if (cible === etape) return
    if (cible > etape) {
      if (saisieEnCours) {
        setAlerte(SAISIE_EN_COURS)
        return
      }
      if (!(await gardeRef.current())) return
    } else if (saisieEnCours) {
      setAlerte(SAISIE_EN_COURS)
      return
    }
    setAlerte(null)
    setSaisieEnCours(false)
    gardeRef.current = async () => true
    setEtape(cible)
    window.scrollTo(0, 0)
    // le titre de l'étape reçoit le focus : les lecteurs d'écran annoncent la nouvelle étape
    window.setTimeout(() => titre.current?.focus(), 0)
  }

  const section = (() => {
    switch (etape) {
      case 0:
        return <SectionGenerale declaration={declaration} lectureSeule={lectureSeule} onEnregistree={setDeclaration} gardeRef={gardeRef} />
      case 1:
        return <SectionElements config={SECTION_IMMOBILIERS} declarationId={declaration.id} lectureSeule={lectureSeule} onSaisieEnCours={signalerSaisie} />
      case 2:
        return <SectionElements config={SECTION_MOBILIERS} declarationId={declaration.id} lectureSeule={lectureSeule} onSaisieEnCours={signalerSaisie} />
      case 3:
        return <SectionElements config={SECTION_REVENUS} declarationId={declaration.id} lectureSeule={lectureSeule} onSaisieEnCours={signalerSaisie} />
      case 4:
        return <SectionElements config={SECTION_FAMILLE} declarationId={declaration.id} lectureSeule={lectureSeule} onSaisieEnCours={signalerSaisie} />
      case 5:
        return <SectionPieces declarationId={declaration.id} lectureSeule={lectureSeule} />
      default:
        return <SectionSoumission declaration={declaration} onSoumise={setDeclaration} />
    }
  })()

  return (
    <>
      <Banner
        title={TYPE_LABELS[declaration.type]}
        subtitle={`${STATUT_DECLARATION_LABELS[declaration.statut]}${declaration.anneeReference ? ` · année ${declaration.anneeReference}` : ''}${declaration.numeroDepot ? ` · n° ${declaration.numeroDepot}` : ''}`}
      />
      <main className="ds-container dop-formulaire">
        <nav aria-label="Étapes de la déclaration">
          <ol className="dop-stepper">
            {ETAPES.map((libelle, i) => (
              <li key={libelle} className={i < etape ? 'dop-stepper__done' : undefined}>
                <button type="button" aria-current={i === etape ? 'step' : undefined} onClick={() => void allerA(i)}>
                  <span className="dop-stepper__num">{i + 1}</span>
                  <span>{libelle}</span>
                </button>
              </li>
            ))}
          </ol>
        </nav>
        <Card>
          <h2 ref={titre} tabIndex={-1} className="dop-etape-titre">
            Étape {etape + 1} sur {ETAPES.length} : {ETAPES[etape]}
          </h2>
          {lectureSeule && etape < ETAPES.length - 1 && (
            <Alert tone="info">Déclaration déposée : consultation seulement.</Alert>
          )}
          {alerte && <Alert tone="warning">{alerte}</Alert>}
          {section}
          <div className="ds-actions dop-etape-nav">
            {etape > 0 && (
              <Button variant="secondary" onClick={() => void allerA(etape - 1)}>
                Étape précédente
              </Button>
            )}
            {etape < ETAPES.length - 1 && <Button onClick={() => void allerA(etape + 1)}>Étape suivante</Button>}
          </div>
        </Card>
      </main>
    </>
  )
}

export default FormulaireDeclaration
