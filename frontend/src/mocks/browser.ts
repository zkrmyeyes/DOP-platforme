// S83 - Démarrage des maquettes d'API dans le navigateur. Le service worker de MSW est servi par le serveur de
// développement de Vite (plugin msw, voir vite.config.ts) : il n'existe pas dans le build de production.
// Ce module n'est chargé que par main.tsx, en développement et avec VITE_USE_MOCKS=true.
import { setupWorker } from 'msw/browser'
import { handlers } from './handlers'

export async function demarrerMaquettes(): Promise<void> {
  const worker = setupWorker(...handlers)
  await worker.start({
    quiet: true,
    // Appels sans maquette : ils partent vers le vrai backend (proxy /api de Vite) ; seuls ceux de l'API sont
    // signalés dans la console, pas les modules et fichiers servis par Vite.
    onUnhandledFrame({ frame, defaults }) {
      const data = frame.data as { request?: Request }
      if (data.request && new URL(data.request.url).pathname.startsWith('/api/')) defaults.warn()
    },
  })
  console.info(
    "[DOP] Maquettes d'API actives (VITE_USE_MOCKS=true) : connexion, inscription, assujettis. " +
      'Comptes de démonstration : frontend/README.md.',
  )
}
