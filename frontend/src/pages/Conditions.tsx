import { LegalPage } from './LegalPage'
import { riche, useT } from '../i18n'

function Conditions() {
  const t = useT()
  return (
    <LegalPage title={t('conditions.conditionsDUtilisation')} subtitle={t('conditions.lesReglesPourUtiliserLaPlateforme')}>
      <h2>{t('conditions.objet')}</h2>
      <p>
        {t('conditions.dopPlatformPermetDeVerifierSon')}
      </p>

      <h2>{t('conditions.quiPeutSInscrire')}</h2>
      <p>
        {t('conditions.leServiceEstReserveAuxPersonnes')}
      </p>

      <h2>{t('conditions.vosEngagements')}</h2>
      <ul>
        <li>{t('conditions.fournirDesInformationsExactes')}</li>
        <li>{t('conditions.garderVotreMotDePasseConfidentiel')}</li>
        <li>{t('conditions.nePasTenterDeContournerLa')}</li>
      </ul>

      <h2>{t('conditions.disponibilite')}</h2>
      <p>{t('conditions.laPlateformeEstFournieEnL')}</p>

      <h2>{t('conditions.proprieteIntellectuelle')}</h2>
      <p>
        {riche(t('conditions.leContenuEtLeCodeDu'), [(c) => <a href="#/licences">{c}</a>])}
      </p>

      <h2>{t('conditions.donneesPersonnelles')}</h2>
      <p>
        {riche(t('conditions.leTraitementDeVosDonneesEst'), [(c) => <a href="#/confidentialite">{c}</a>])}
      </p>

      <h2>{t('conditions.modificationEtDroitApplicable')}</h2>
      <p>{t('conditions.aCompleterConditionsDeModificationDe')}</p>
    </LegalPage>
  )
}

export default Conditions
