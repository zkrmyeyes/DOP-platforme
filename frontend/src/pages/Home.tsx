import { useState } from 'react'
import { getHealth } from '../api/endpoints'
import { Alert, Banner, Button, Card, Spinner, Stat, StatGrid, StatusBadge, Tile, TileGrid } from '../design-system'
import type { StatusTone } from '../design-system'
import { useT } from '../i18n'
import type { Cle } from '../i18n'

type HealthStatus = 'idle' | 'loading' | 'UP' | 'DOWN' | 'unreachable'

const TONES: Record<Exclude<HealthStatus, 'idle' | 'loading'>, StatusTone> = {
  UP: 'success',
  DOWN: 'danger',
  unreachable: 'warning',
}
const LABELS: Record<Exclude<HealthStatus, 'idle' | 'loading'>, Cle> = {
  UP: 'accueil.etatUp',
  DOWN: 'accueil.etatDown',
  unreachable: 'accueil.etatInjoignable',
}

const iconProps = { viewBox: '0 0 40 40', fill: 'none', stroke: 'currentColor', strokeWidth: 2, strokeLinejoin: 'round', strokeLinecap: 'round' } as const
const CheckIcon = (
  <svg {...iconProps}>
    <circle cx="20" cy="20" r="15" />
    <path d="M12 20.5l5.5 5.5L28 15" />
  </svg>
)
const UserPlusIcon = (
  <svg {...iconProps}>
    <circle cx="16" cy="14" r="6" />
    <path d="M4 35c1-8 5-12 12-12s9 2 11 6M30 24v10M25 29h10" />
  </svg>
)
const LockIcon = (
  <svg {...iconProps}>
    <rect x="8" y="18" width="24" height="16" rx="2" />
    <path d="M13 18v-5a7 7 0 0114 0v5" />
  </svg>
)
const ListIcon = (
  <svg {...iconProps}>
    <path d="M13 11h20M13 20h20M13 29h20" />
    <circle cx="7" cy="11" r="1.5" />
    <circle cx="7" cy="20" r="1.5" />
    <circle cx="7" cy="29" r="1.5" />
  </svg>
)

function Home() {
  const t = useT()
  const [status, setStatus] = useState<HealthStatus>('idle')

  async function checkHealth() {
    setStatus('loading')
    try {
      const health = await getHealth()
      setStatus(health.status === 'UP' ? 'UP' : 'DOWN')
    } catch {
      setStatus('unreachable')
    }
  }

  return (
    <>
      <Banner title={t('accueil.titre')} subtitle={t('accueil.sousTitre')} />
      <main className="ds-container">
        <StatGrid>
          <Stat value="1 250" label={t('accueil.assujettisSuivisChiffreFictif')} />
          <Stat value="87 %" label={t('accueil.declarationsDeposeesATempsChiffreFictif')} />
          <Stat value="48" label={t('accueil.organismesConcernesChiffreFictif')} />
        </StatGrid>

        <h2>{t('accueil.queSouhaitezVousFaire')}</h2>
        <TileGrid>
          <Tile title={t('accueil.jeVerifieMaSituation')} icon={CheckIcon} href="#/espace-declarant" moreLabel={t('commun.voirPlus')}>
            {t('accueil.savoirSiJeFigureSurLa')}
          </Tile>
          <Tile title={t('accueil.jeCreeMonCompte')} icon={UserPlusIcon} href="#/inscription" moreLabel={t('commun.voirPlus')}>
            {t('accueil.mInscrireAvecMonAdresseE')}
          </Tile>
          <Tile title={t('accueil.jeMeConnecte')} icon={LockIcon} href="#/connexion" moreLabel={t('commun.voirPlus')}>
            {t('accueil.retrouverMonEspaceDeclarantOuLa')}
          </Tile>
          <Tile title={t('accueil.jeConsulteLesAssujettis')} icon={ListIcon} href="#/assujettis" moreLabel={t('commun.voirPlus')}>
            {t('accueil.suivreLesEcheancesDeDeclarationAutorite')}
          </Tile>
        </TileGrid>

        <h2>{t('accueil.lesEtapes')}</h2>
        <ol style={{ paddingInlineStart: 'var(--space-5)', maxWidth: '40rem' }}>
          <li>{t('accueil.creezVotreCompteEtConnectezVous')}</li>
          <li>{t('accueil.verifiezQueVousEtesSoumisA')}</li>
          <li>{t('accueil.deposezVotreDeclarationAvantLEcheance')}</li>
        </ol>

        <h2>{t('accueil.etatDeLaPlateforme')}</h2>
        <Card>
          <p>{t('accueil.verifiezQueLApiRepond')}</p>
          <Button variant="secondary" onClick={checkHealth} disabled={status === 'loading'}>
            {t('accueil.verifierLEtatDeLApi')}
          </Button>
          <div style={{ marginTop: 'var(--space-4)' }} aria-live="polite">
            {status === 'loading' && <Spinner label={t('accueil.verificationEnCours')} />}
            {status !== 'idle' && status !== 'loading' && (
              <p>
                {t('accueil.etatDeLApi')} <StatusBadge tone={TONES[status]}>{t(LABELS[status])}</StatusBadge>
              </p>
            )}
            {status === 'unreachable' && (
              <Alert tone="warning">{t('accueil.lApiGatewayNeRepondPas')}</Alert>
            )}
          </div>
        </Card>
      </main>
    </>
  )
}

export default Home
