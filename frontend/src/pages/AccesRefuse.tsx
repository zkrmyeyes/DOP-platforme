import { useAuth } from '../auth/AuthContext'
import { accueilDuRole } from '../auth/navigation'
import { ROLE_LABELS } from '../auth/roles'
import { Banner, ButtonLink } from '../design-system'

// S43 : connecté, mais avec un rôle qui ne donne pas accès à cette page.
function AccesRefuse() {
  const { session } = useAuth()
  return (
    <>
      <Banner title="Accès refusé" subtitle="Cette page n'est pas accessible avec votre rôle." />
      <main className="ds-container">
        <p>
          {session
            ? `Vous êtes connecté en tant que ${ROLE_LABELS[session.role].toLowerCase()}. Si vous pensez devoir y accéder, contactez l'administrateur de la plateforme.`
            : 'Connectez-vous avec un compte autorisé.'}
        </p>
        <div className="ds-actions">
          <ButtonLink href={`#${session ? accueilDuRole(session.role) : '/'}`}>Retour à mon espace</ButtonLink>
        </div>
      </main>
    </>
  )
}

export default AccesRefuse
