import { Banner, Breadcrumb, Card, Details } from '../design-system'
import { riche, useT } from '../i18n'

// Texte de maquette : à compléter et à faire valider par l'équipe.
function Aide() {
  const t = useT()
  return (
    <>
      <Breadcrumb items={[{ label: t('navigation.accueil'), href: '#/' }, { label: t('aide.aideEtContact') }]} />
      <Banner title={t('aide.aideEtContact')} subtitle={t('aide.lesReponsesAuxQuestionsLesPlus')} />
      <main className="ds-container" style={{ maxWidth: '48rem' }}>
        <h2 style={{ marginTop: 0 }}>{t('aide.questionsFrequentes')}</h2>
        <Details summary={t('aide.quiDoitDeposerUneDeclarationDe')}>
          <p>
            {t('aide.lesPersonnesFigurantSurLaListe')}
          </p>
        </Details>
        <Details summary={t('aide.commentSavoirSiJeFigureSur')}>
          <p>
            {t('aide.connectezVousPuisOuvrezEspaceDeclarant')}
          </p>
        </Details>
        <Details summary={t('aide.queFaireSiMonEcheanceEst')}>
          <p>{t('aide.deposezVotreDeclarationDesQuePossible')}</p>
        </Details>
        <Details summary={t('aide.jAiOublieMonMotDe')}>
          <p>{t('aide.laReinitialisationDuMotDePasse')}</p>
        </Details>
        <Details summary={t('aide.mesDonneesSontEllesProtegees')}>
          <p>{t('aide.vosDonneesNeSontAccessiblesQu')}</p>
        </Details>

        <h2>{t('aide.nousContacter')}</h2>
        <Card>
          <p>
            {riche(t('aide.pourUneQuestionQueVousNe'), [(c) => <a href="mailto:contact@dop.example">{c}</a>])}
          </p>
          <p style={{ marginBottom: 0 }}>{t('aide.adresseFictiveCettePlateformeEstUn')}</p>
        </Card>
      </main>
    </>
  )
}

export default Aide
