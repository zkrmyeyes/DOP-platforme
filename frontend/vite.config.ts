import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { msw } from 'msw/vite'

// En développement, le navigateur ne parle qu'à une seule origine (le serveur Vite).
// Vite relaie /api/... vers l'API Gateway en retirant le préfixe /api :
// aucune configuration CORS n'est nécessaire côté backend.
// S57 : la gateway ne parle que HTTPS (TLS 1.3) et son certificat est vérifié ; lancer Vite avec
// NODE_EXTRA_CA_CERTS=../infra/tls/ca.crt (autorité de test copiée par scripts/tls-ca.sh, voir docs/tls.md).
export default defineConfig({
  // S83 : le plugin msw sert le service worker des maquettes d'API (src/mocks) au serveur de développement
  // seulement (apply: 'serve') ; il n'est jamais ajouté au build (vérifié dans dist/ par la CI).
  plugins: [react(), { ...msw({ mode: 'worker-only' }), apply: 'serve' }],
  server: {
    proxy: {
      '/api': {
        target: 'https://localhost:8443',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/api/, ''),
      },
    },
  },
})
