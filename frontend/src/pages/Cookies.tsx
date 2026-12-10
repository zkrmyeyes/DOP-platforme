import { Button, Table } from '../design-system'
import { useConsent } from '../consent'
import { LegalPage } from './LegalPage'
import { riche, useT } from '../i18n'

function Cookies() {
  const t = useT()
  const consent = useConsent()
  const status =
    consent.choice === 'accepted'
      ? t('cookies.choixAccepte')
      : consent.choice === 'refused'
        ? t('cookies.choixRefuse')
        : t('cookies.aucunChoix')

  return (
    <LegalPage title={t('cookies.politiqueDeCookies')} subtitle={t('cookies.ceQueLeSiteGardeSur')}>
      <p>
        {riche(t('cookies.ceSiteNUtiliseAucunCookie'), [(c) => <strong>{c}</strong>])}
      </p>

      <Table caption={t('cookies.informationsConserveesSurVotreAppareil')}>
        <thead>
          <tr>
            <th scope="col">{t('cookies.nom')}</th>
            <th scope="col">{t('cookies.aQuoiCaSert')}</th>
            <th scope="col">{t('cookies.categorie')}</th>
            <th scope="col">{t('cookies.duree')}</th>
            <th scope="col">{t('cookies.votreAccord')}</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <td>{t('cookies.dopConsent')}</td>
            <td>{t('cookies.retenirVotreChoixSurCettePage')}</td>
            <td>{t('cookies.essentiel')}</td>
            <td>{t('cookies.jusquACeQueVousL')}</td>
            <td>{t('cookies.nonRequis')}</td>
          </tr>
          <tr>
            <td>{t('cookies.jetonDeConnexion')}</td>
            <td>{t('cookies.vousGarderConnectePendantVotreSession')}</td>
            <td>{t('cookies.essentiel')}</td>
            <td>{t('cookies.enMemoire15MinutesEffaceA')}</td>
            <td>{t('cookies.nonRequis')}</td>
          </tr>
          <tr>
            <td>{t('cookies.dopAccessibility')}</td>
            <td>{t('cookies.retenirLaTailleDuTexteEt')}</td>
            <td>{t('cookies.preference')}</td>
            <td>{t('cookies.jusquACeQueVousL')}</td>
            <td>{t('cookies.requis')}</td>
          </tr>
        </tbody>
      </Table>

      <h2>{t('cookies.votreChoix')}</h2>
      <p>{status}</p>
      <Button variant="secondary" onClick={consent.reopen}>
        {t('cookies.modifierMonChoix')}
      </Button>
    </LegalPage>
  )
}

export default Cookies
