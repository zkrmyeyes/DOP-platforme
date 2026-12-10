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

createRoot(root).render(
  <StrictMode>
    <Page />
  </StrictMode>,
)
