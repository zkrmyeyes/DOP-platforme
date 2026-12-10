import type { ReactNode } from 'react'

interface CardProps {
  title?: string
  /** Niveau du titre (3 par défaut) : 2 quand la carte suit directement le titre de la page (S85, ordre des titres). */
  niveau?: 2 | 3
  children: ReactNode
}

export function Card({ title, niveau = 3, children }: CardProps) {
  const Titre = niveau === 2 ? 'h2' : 'h3'
  return (
    <section className="ds-card">
      {title && <Titre className="ds-card__title">{title}</Titre>}
      {children}
    </section>
  )
}
