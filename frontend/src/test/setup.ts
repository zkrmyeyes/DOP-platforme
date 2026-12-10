// Assertions sur le DOM (toHaveAttribute, toBeChecked, toHaveAccessibleDescription…), S84.
import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach, vi } from 'vitest'

// Sans le mode « globals » de Vitest, Testing Library ne nettoie pas le DOM seul entre deux tests.
afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

// jsdom n'implémente pas encore showModal/close de <dialog> (utilisés par le composant Modal).
if (typeof HTMLDialogElement !== 'undefined' && !HTMLDialogElement.prototype.showModal) {
  HTMLDialogElement.prototype.showModal = function showModal(this: HTMLDialogElement) {
    this.setAttribute('open', '')
  }
  HTMLDialogElement.prototype.close = function close(this: HTMLDialogElement) {
    this.removeAttribute('open')
    this.dispatchEvent(new Event('close'))
  }
}
