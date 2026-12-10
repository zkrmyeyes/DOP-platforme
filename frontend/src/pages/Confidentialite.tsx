import { LegalPage } from './LegalPage'
import { riche, useT } from '../i18n'

function Confidentialite() {
  const t = useT()
  return (
    <LegalPage title={t('confidentialite.politiqueDeConfidentialite')} subtitle={t('confidentialite.quellesDonneesNousUtilisonsPourquoiEt')}>
      <h2>{t('confidentialite.quiEstResponsable')}</h2>
      <p>
        {t('confidentialite.dopPlatformEstUnProjetAcademique')}
      </p>

      <h2>{t('confidentialite.lesDonneesQueNousCollectons')}</h2>
      <p>{t('confidentialite.nousNeDemandonsQueLeStrict')}</p>
      <ul>
        <li>{t('confidentialite.votreAdresseEMailPourIdentifier')}</li>
        <li>{t('confidentialite.votreMotDePasseStockeUniquement')}</li>
        <li>{t('confidentialite.lesInformationsDeDeclarationQueVous')}</li>
        <li>{t('confidentialite.unJournalDesConsultationsDUne')}</li>
      </ul>
      <p>
        {riche(t('confidentialite.nousNeDemandonsNiDateDe'), [(c) => <a href="#/cookies">{c}</a>])}
      </p>

      <h2>{t('confidentialite.pourquoi')}</h2>
      <ul>
        <li>{t('confidentialite.creerEtSecuriserVotreCompte')}</li>
        <li>{t('confidentialite.verifierSiVousEtesSoumisA')}</li>
        <li>{t('confidentialite.recevoirEtSuivreVotreDeclaration')}</li>
        <li>{t('confidentialite.vousEnvoyerDesRappelsDEcheance')}</li>
      </ul>

      <h2>{t('confidentialite.surQuelleBase')}</h2>
      <p>
        {t('confidentialite.leTraitementDeVotreDeclarationReleve')}
      </p>

      <h2>{t('confidentialite.combienDeTemps')}</h2>
      <p>{t('confidentialite.aCompleterDureeDeConservationDu')}</p>

      <h2>{t('confidentialite.quiVoitVosDonnees')}</h2>
      <p>
        {t('confidentialite.seulesLesPersonnesHabiliteesVousEt')}
      </p>

      <h2>{t('confidentialite.vosDroits')}</h2>
      <p>{t('confidentialite.vousPouvezAToutMoment')}</p>
      <ul>
        <li>{t('confidentialite.accederAVosDonneesEtDemander')}</li>
        <li>
          {riche(t('confidentialite.demanderLeurSuppressionFormulaireDe'), [(c) => <a href="#/suppression-donnees">{c}</a>])}
        </li>
        <li>
          {riche(t('confidentialite.vousOpposerAuxEMailsSe'), [(c) => <a href="#/desabonnement">{c}</a>])}
        </li>
        <li>{t('confidentialite.modifierVotreChoixSurLesCookies')}</li>
      </ul>
      <p>
        {t('confidentialite.vousPouvezAussiSaisirLaCommission')}
      </p>

      <h2>{t('confidentialite.mineurs')}</h2>
      <p>
        {t('confidentialite.leServiceEstReserveAuxPersonnes')}
      </p>
    </LegalPage>
  )
}

export default Confidentialite
