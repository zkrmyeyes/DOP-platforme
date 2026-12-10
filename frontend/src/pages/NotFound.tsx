import { Banner, ButtonLink } from '../design-system'
import { useT } from '../i18n'

function NotFound() {
  const t = useT()
  return (
    <>
      <Banner title={t('pageIntrouvable.pageIntrouvable')} subtitle={t('pageIntrouvable.lAdresseDemandeeNExistePas')} />
      <main className="ds-container">
        <p>{t('pageIntrouvable.verifiezLAdresseSaisieOuRevenez')}</p>
        <ButtonLink href="#/">{t('pageIntrouvable.retourALAccueil')}</ButtonLink>
      </main>
    </>
  )
}

export default NotFound
