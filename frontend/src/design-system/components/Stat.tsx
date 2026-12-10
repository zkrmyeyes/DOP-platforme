import type { ReactNode } from 'react'

interface StatProps {
  value: string
  label: string
}

// Chiffre clé : une grande valeur et son libellé.
export function Stat({ value, label }: StatProps) {
  return (
    <div className="ds-stat">
      {/* bdi : « 1 250 » reste dans cet ordre dans une page écrite de droite à gauche (arabe) */}
      <p className="ds-stat__value">
        <bdi>{value}</bdi>
      </p>
      <p className="ds-stat__label">{label}</p>
    </div>
  )
}

export function StatGrid({ children }: { children: ReactNode }) {
  return <div className="ds-stats">{children}</div>
}
