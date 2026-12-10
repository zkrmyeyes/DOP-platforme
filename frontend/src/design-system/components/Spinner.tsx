import { useT } from '../../i18n'

interface SpinnerProps {
  /** Texte lu par les lecteurs d'écran. */
  label?: string
}

export function Spinner({ label }: SpinnerProps) {
  const t = useT()
  return (
    <span role="status">
      <span className="ds-spinner" aria-hidden="true" />
      <span className="ds-visually-hidden">{label ?? t('commun.chargement')}</span>
    </span>
  )
}
