import { useId } from 'react'
import type { ReactNode } from 'react'

interface TableProps {
  /** Titre lu par les lecteurs d'écran, affiché au-dessus du tableau. */
  caption: string
  children: ReactNode
}

// Enveloppe stylée : le contenu (thead, tbody, th scope="col") reste du HTML sémantique standard.
// S85 : sur petit écran, le tableau défile dans son cadre plutôt que d'élargir la page ; le cadre est une région
// nommée par la légende et atteignable au clavier, pour pouvoir le faire défiler sans souris (WCAG 2.1.1).
export function Table({ caption, children }: TableProps) {
  const id = useId()
  return (
    // eslint-disable-next-line jsx-a11y-x/no-noninteractive-tabindex -- région défilante : le clavier doit pouvoir la faire défiler
    <div className="ds-table-wrap" role="region" aria-labelledby={id} tabIndex={0}>
      <table className="ds-table">
        <caption id={id}>{caption}</caption>
        {children}
      </table>
    </div>
  )
}
