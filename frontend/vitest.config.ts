import { defineConfig } from 'vitest/config'
import react from '@vitejs/plugin-react'

// Tests du front (S42) : composants rendus dans un DOM simulé (jsdom), appels réseau simulés.
export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.{ts,tsx}'],
    setupFiles: ['src/test/setup.ts'],
    restoreMocks: true,
  },
})
