import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import App from './App'
import UiGuide from './pages/UiGuide'

const root = document.getElementById('root')
if (!root) {
  throw new Error('Élément #root introuvable dans index.html')
}

// /ui (adresse réelle, servie par le repli SPA de nginx) affiche le guide de style du design system, autonome ;
// tout le reste passe par le routeur de l'application (#/...).
const Page = window.location.pathname === '/ui' ? UiGuide : App

// S83 : maquettes d'API (MSW), en développement seulement et sur demande (VITE_USE_MOCKS=true). Au build de
// production, import.meta.env.DEV vaut false : la condition disparaît, et le module ./mocks avec elle (vérifié
// dans dist/ par la CI). Si les maquettes ne démarrent pas, l'application s'affiche quand même, sur le vrai backend.
async function maquettesSiDemandees(): Promise<void> {
  if (import.meta.env.DEV && import.meta.env.VITE_USE_MOCKS === 'true') {
    const { demarrerMaquettes } = await import('./mocks/browser')
    await demarrerMaquettes()
  }
}

maquettesSiDemandees()
  .catch((erreur: unknown) => console.error("[DOP] Maquettes d'API non démarrées :", erreur))
  .finally(() =>
    createRoot(root).render(
      <StrictMode>
        <Page />
      </StrictMode>,
    ),
  )
