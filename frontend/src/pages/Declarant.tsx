import { verifierMonStatut } from '../api/endpoints'
import type { VerificationResponse } from '../api/types'
import { useApi } from '../api/useApi'
import { Chargement } from '../components/Chargement'
import { Alert, Banner, Breadcrumb, Card, StatusBadge, Tile, TileGrid } from '../design-system'
import { formatDate } from '../format'
import { STATUT_LABELS, STATUT_TONES } from './libelles'

const iconProps = { viewBox: '0 0 40 40', fill: 'none', stroke: 'currentColor', strokeWidth: 2, strokeLinejoin: 'round', strokeLinecap: 'round' } as const
const DocumentIcon = (
  <svg {...iconProps}>
    <path d="M10 4h14l8 8v24H10z" />
    <path d="M24 4v8h8M15 20h12M15 26h12M15 32h8" />
  </svg>
)
const UserIcon = (
  <svg {...iconProps}>
    <circle cx="20" cy="14" r="6" />
    <path d="M7 35c1-8 6-12 13-12s12 4 13 12" />
  </svg>
)

// Espace du déclarant (S43) : sa situation sur la liste des assujettis et ses échéances (GET /assujettis/me/verification).
function Declarant() {
  const verification = useApi(verifierMonStatut)
  return (
    <>
      <Breadcrumb items={[{ label: 'Accueil', href: '#/' }, { label: 'Espace déclarant' }]} />
      <Banner title="Mon espace déclarant" subtitle="Votre situation et votre échéance" />
      <main className="ds-container">
        <Chargement etat={verification} recharger={verification.recharger} libelle="Vérification de votre situation…">
          {(v) => <Situation v={v} />}
        </Chargement>

        <h2>Mes démarches</h2>
        <TileGrid>
          <Tile title="Mes déclarations" icon={DocumentIcon} href="#/declarations" moreLabel="Ouvrir">
            Créer, reprendre ou consulter vos déclarations de patrimoine et télécharger vos récépissés.
          </Tile>
          <Tile title="Mon profil" icon={UserIcon}>
            Disponible prochainement.
          </Tile>
        </TileGrid>
      </main>
    </>
  )
}

function Situation({ v }: { v: VerificationResponse }) {
  const tone = !v.assujetti ? 'info' : v.depotAutorise ? 'success' : 'warning'
  return (
    <>
      <Alert tone={tone} title="Votre situation">
        {v.message ?? (v.assujetti ? 'Vous figurez sur la liste des assujettis.' : 'Vous ne figurez sur aucune liste d’assujettis.')}
      </Alert>
      {v.assujetti && (
        <>
          <h2>Échéances</h2>
          <Card>
            <dl className="dop-dl">
              <dt>Déclaration à déposer avant le</dt>
              <dd>
                {formatDate(v.echeanceDeclaration)}{' '}
                {v.statutEcheance && <StatusBadge tone={STATUT_TONES[v.statutEcheance]}>{STATUT_LABELS[v.statutEcheance]}</StatusBadge>}
              </dd>
              <dt>Renouvellement</dt>
              <dd>{formatDate(v.echeanceRenouvellement)}</dd>
            </dl>
          </Card>
        </>
      )}
    </>
  )
}

export default Declarant
