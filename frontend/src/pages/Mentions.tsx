import { Alert, Banner, Breadcrumb } from '../design-system'
import { useT } from '../i18n'

// Texte de maquette : chaque section est à compléter et à faire valider par l'équipe.
function Mentions() {
  const t = useT()
  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('mentions.mentionsLegales') }]} />
      <Banner title={t('mentions.mentionsLegales')} subtitle={t('mentions.informationsSurLaPlateformeEtVos')} />
      <main className="ds-container" style={{ maxWidth: '48rem' }}>
        <Alert tone="info" title={t('mentions.texteDeMaquette')}>
          {t('mentions.cesMentionsSontUnExempleDe')}
        </Alert>

        <h2>{t('mentions.editeur')}</h2>
        <p>
          {t('mentions.dopPlatformEstUnProjetAcademique')}
        </p>

        <h2>{t('mentions.hebergement')}</h2>
        <p>{t('mentions.aCompleterNomEtAdresseDe')}</p>

        <h2>{t('mentions.donneesPersonnelles')}</h2>
        <p>
          {t('mentions.laPlateformeTraiteDesDonneesPersonnelles')}
        </p>

        <h2>{t('mentions.accessibilite')}</h2>
        <p>
          {t('mentions.lInterfaceViseLaConformiteWcag')}
        </p>
      </main>
    </>
  )
}

export default Mentions
