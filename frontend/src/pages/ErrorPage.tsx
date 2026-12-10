import { isRouteErrorResponse, useRouteError } from 'react-router'
import { Banner, Button, ButtonLink } from '../design-system'
import { useT } from '../i18n'

// Page d'erreur du routeur (S81) : panne d'affichage d'une page, ou fichier de page introuvable après une mise à
// jour du site. Aucun détail technique n'est montré à l'utilisateur ; il est écrit dans la console du navigateur.
function ErrorPage() {
  const t = useT()
  const error = useRouteError()
  if (isRouteErrorResponse(error) && error.status === 404) {
    return (
      <Message titre={t('pageErreur.pageIntrouvable')} sousTitre={t('pageErreur.lAdresseDemandeeNExistePas')} />
    )
  }
  console.error(error)
  return (
    <Message
      titre={t('pageErreur.uneErreurEstSurvenue')}
      sousTitre={t('pageErreur.laPageNAPasPu')}
      rechargement
    />
  )
}

function Message({ titre, sousTitre, rechargement = false }: { titre: string; sousTitre: string; rechargement?: boolean }) {
  const t = useT()
  return (
    <>
      <Banner title={titre} subtitle={sousTitre} />
      <main className="ds-container">
        {rechargement && (
          <p>
            {t('pageErreur.rechargezLaPageSiLeProbleme')}
          </p>
        )}
        <div className="ds-actions">
          {rechargement && <Button onClick={() => window.location.reload()}>{t('pageErreur.rechargerLaPage')}</Button>}
          <ButtonLink href="#/" variant={rechargement ? 'secondary' : 'primary'}>
            {t('pageErreur.retourALAccueil')}
          </ButtonLink>
        </div>
      </main>
    </>
  )
}

export default ErrorPage
