import { isRouteErrorResponse, useRouteError } from 'react-router'
import { Banner, Button, ButtonLink } from '../design-system'

// Page d'erreur du routeur (S81) : panne d'affichage d'une page, ou fichier de page introuvable après une mise à
// jour du site. Aucun détail technique n'est montré à l'utilisateur ; il est écrit dans la console du navigateur.
function ErrorPage() {
  const error = useRouteError()
  if (isRouteErrorResponse(error) && error.status === 404) {
    return (
      <Message titre="Page introuvable" sousTitre="L'adresse demandée n'existe pas ou a été déplacée." />
    )
  }
  console.error(error)
  return (
    <Message
      titre="Une erreur est survenue"
      sousTitre="La page n'a pas pu s'afficher. Vos données n'ont pas été modifiées."
      rechargement
    />
  )
}

function Message({ titre, sousTitre, rechargement = false }: { titre: string; sousTitre: string; rechargement?: boolean }) {
  return (
    <>
      <Banner title={titre} subtitle={sousTitre} />
      <main className="ds-container">
        {rechargement && (
          <p>
            Rechargez la page. Si le problème persiste, revenez à l'accueil ou consultez la page d'aide.
          </p>
        )}
        <div className="ds-actions">
          {rechargement && <Button onClick={() => window.location.reload()}>Recharger la page</Button>}
          <ButtonLink href="#/" variant={rechargement ? 'secondary' : 'primary'}>
            Retour à l'accueil
          </ButtonLink>
        </div>
      </main>
    </>
  )
}

export default ErrorPage
