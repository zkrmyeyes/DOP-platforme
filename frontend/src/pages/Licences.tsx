import { Table } from '../design-system'
import { LegalPage } from './LegalPage'
import { riche, useT } from '../i18n'

function Licences() {
  const t = useT()
  return (
    <LegalPage title={t('licences.licencesEtCredits')} subtitle={t('licences.lesPolicesImagesEtBibliothequesUtilisees')} draft={false}>
      <h2>{t('licences.polices')}</h2>
      <p>{t('licences.lesDeuxPolicesSontHebergeesAvec')}</p>
      <Table caption={t('licences.policesUtilisees')}>
        <thead>
          <tr>
            <th scope="col">{t('licences.police')}</th>
            <th scope="col">{t('licences.usage')}</th>
            <th scope="col">{t('licences.auteurs')}</th>
            <th scope="col">{t('licences.licence')}</th>
          </tr>
        </thead>
        <tbody>
          <tr>
            <td>{t('licences.amiri')}</td>
            <td>{t('licences.titres')}</td>
            <td>{t('licences.theAmiriProjectAuthors')}</td>
            <td>
              <a href="/licenses/OFL-Amiri.txt" target="_blank" rel="noopener noreferrer">
                {t('licences.silOpenFontLicense11')}
              </a>
            </td>
          </tr>
          <tr>
            <td>{t('licences.ibmPlexSansArabic')}</td>
            <td>{t('licences.texte')}</td>
            <td>{t('licences.ibmCorp')}</td>
            <td>
              <a href="/licenses/OFL-IBM-Plex-Sans-Arabic.txt" target="_blank" rel="noopener noreferrer">
                {t('licences.silOpenFontLicense11')}
              </a>
            </td>
          </tr>
        </tbody>
      </Table>

      <h2>{t('licences.images')}</h2>
      <ul>
        <li>
          {riche(t('licences.logoDopCreeParLEquipe'), [(c) => <strong>{c}</strong>])}
        </li>
        <li>
          {riche(t('licences.motifsEnEtoileAHuitBranches'), [(c) => <strong>{c}</strong>])}
        </li>
        <li>{t('licences.leSiteNUtiliseAucunePhotographie')}</li>
      </ul>

      <h2>{t('licences.bibliotheques')}</h2>
      <p>
        {t('licences.lInterfaceEstConstruiteAvecReact')}
      </p>
    </LegalPage>
  )
}

export default Licences
