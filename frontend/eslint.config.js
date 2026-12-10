// S84 - Qualité du code front, vérifiée en CI (frontend.yml) : règles JavaScript et TypeScript recommandées, règles
// des hooks React et accessibilité du JSX (S85). La vérification des types reste faite par tsc (TypeScript 7) dans
// `npm run build` ; typescript-eslint utilise l'API de TypeScript 6 (paquet "typescript", voir package.json).
import js from '@eslint/js'
import { defineConfig, globalIgnores } from 'eslint/config'
import jsxA11y from 'eslint-plugin-jsx-a11y-x'
import reactHooks from 'eslint-plugin-react-hooks'
import globals from 'globals'
import tseslint from 'typescript-eslint'

export default defineConfig([
  globalIgnores(['dist/', 'coverage/']),
  {
    files: ['**/*.{ts,tsx}'],
    extends: [js.configs.recommended, tseslint.configs.recommended, reactHooks.configs.flat.recommended,
      jsxA11y.configs.recommended],
    languageOptions: {
      ecmaVersion: 2022,
      globals: globals.browser,
    },
    linterOptions: {
      reportUnusedDisableDirectives: 'error',
    },
    rules: {
      // Variables volontairement ignorées : préfixe "_" (ex. déstructuration pour retirer un champ).
      '@typescript-eslint/no-unused-vars': ['error', {
        argsIgnorePattern: '^_', varsIgnorePattern: '^_', caughtErrorsIgnorePattern: '^_',
      }],
      // Dépendances d'effets incomplètes : erreur, pas simple avertissement (données périmées à l'écran).
      'react-hooks/exhaustive-deps': 'error',
    },
  },
  {
    // Configuration des outils (Vite, Vitest) : exécutée par Node.
    files: ['*.config.{js,ts}'],
    languageOptions: { globals: globals.node },
  },
  {
    // Scripts Node du front (audit d'accessibilité S85).
    files: ['scripts/**/*.mjs'],
    extends: [js.configs.recommended],
    languageOptions: { ecmaVersion: 2024, sourceType: 'module', globals: { ...globals.node, ...globals.browser } },
  },
])
