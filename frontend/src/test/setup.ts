import { cleanup } from '@testing-library/react'
import { afterEach, vi } from 'vitest'

// Sans le mode « globals » de Vitest, Testing Library ne nettoie pas le DOM seul entre deux tests.
afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})
