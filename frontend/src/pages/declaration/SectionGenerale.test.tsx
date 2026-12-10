import { act } from '@testing-library/react'
import { createRoot } from 'react-dom/client'
import { describe, expect, it } from 'vitest'
import { brouillon } from '../../test/declarations'
import { SectionGenerale } from './SectionGenerale'
import type { Garde } from './SectionGenerale'

describe('Étape 1 : vérification avant l’étape suivante', () => {
  it('est en place dès que la section est affichée, même si les effets différés n’ont pas encore tourné', async () => {
    // Un rendu ordinaire (données reçues de l'API) : React exécute les effets useEffect plus tard,
    // dans une autre tâche. Un clic sur « Étape suivante » peut arriver avant : la vérification
    // doit donc déjà être branchée quand la section apparaît dans le DOM.
    const environnement = globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean }
    const avant = environnement.IS_REACT_ACT_ENVIRONMENT
    const parDefaut: Garde = async () => true
    const gardeRef = { current: parDefaut }
    const conteneur = document.createElement('div')
    const racine = createRoot(conteneur)
    environnement.IS_REACT_ACT_ENVIRONMENT = false
    try {
      const gardeAffichee = await new Promise<Garde>((resolve) => {
        const observateur = new MutationObserver(() => {
          observateur.disconnect()
          resolve(gardeRef.current)
        })
        observateur.observe(conteneur, { childList: true, subtree: true })
        racine.render(
          <SectionGenerale declaration={brouillon()} lectureSeule={false} onEnregistree={() => {}} gardeRef={gardeRef} />,
        )
      })
      expect(gardeAffichee).not.toBe(parDefaut)
      // sans année de référence, la vérification bloque le passage à l'étape suivante
      expect(await gardeAffichee()).toBe(false)
    } finally {
      environnement.IS_REACT_ACT_ENVIRONMENT = avant
      act(() => racine.unmount())
    }
  })
})
