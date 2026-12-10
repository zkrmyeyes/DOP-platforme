import { verifierMonStatut } from '../api/endpoints'
import type { VerificationResponse } from '../api/types'
import { useApi } from '../api/useApi'
import { Chargement } from '../components/Chargement'
import { Alert, Banner, Breadcrumb, Card, StatusBadge, Tile, TileGrid } from '../design-system'
import { formatDate } from '../format'
import { STATUT_LABELS, STATUT_TONES } from './libelles'
import { useT } from '../i18n'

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
  const t = useT()
  const verification = useApi(verifierMonStatut)
  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('espaceDeclarant.espaceDeclarant') }]} />
      <Banner title={t('espaceDeclarant.monEspaceDeclarant')} subtitle={t('espaceDeclarant.votreSituationEtVotreEcheance')} />
      <main className="ds-container">
        <Chargement etat={verification} recharger={verification.recharger} libelle={t('espaceDeclarant.verificationDeVotreSituation')}>
          {(v) => <Situation v={v} />}
        </Chargement>

        <h2>{t('espaceDeclarant.mesDemarches')}</h2>
        <TileGrid>
          <Tile title={t('espaceDeclarant.mesDeclarations')} icon={DocumentIcon} href="#/declarations" moreLabel={t('espaceDeclarant.ouvrir')}>
            {t('espaceDeclarant.creerReprendreOuConsulterVosDeclarations')}
          </Tile>
          <Tile title={t('espaceDeclarant.monProfil')} icon={UserIcon}>
            {t('espaceDeclarant.disponibleProchainement')}
          </Tile>
        </TileGrid>
      </main>
    </>
  )
}

function Situation({ v }: { v: VerificationResponse }) {
  const t = useT()
  const tone = !v.assujetti ? 'info' : v.depotAutorise ? 'success' : 'warning'
  return (
    <>
      <Alert tone={tone} title={t('espaceDeclarant.votreSituation')}>
        {v.message ?? (v.assujetti ? t('espaceDeclarant.vousFigurezSurLaListeDes') : t('espaceDeclarant.vousNeFigurezSurAucuneListe'))}
      </Alert>
      {v.assujetti && (
        <>
          <h2>{t('espaceDeclarant.echeances')}</h2>
          <Card>
            <dl className="dop-dl">
              <dt>{t('espaceDeclarant.declarationADeposerAvantLe')}</dt>
              <dd>
                {formatDate(v.echeanceDeclaration)}{' '}
                {v.statutEcheance && <StatusBadge tone={STATUT_TONES[v.statutEcheance]}>{t(STATUT_LABELS[v.statutEcheance])}</StatusBadge>}
              </dd>
              <dt>{t('espaceDeclarant.renouvellement')}</dt>
              <dd>{formatDate(v.echeanceRenouvellement)}</dd>
            </dl>
          </Card>
        </>
      )}
    </>
  )
}

export default Declarant
