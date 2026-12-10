import { useT } from '../../i18n'
interface LanguageSwitchProps {
  lang: 'fr' | 'ar'
  onChange: (lang: 'fr' | 'ar') => void
}

// Sélecteur de langue de la barre utilitaire.
export function LanguageSwitch({ lang, onChange }: LanguageSwitchProps) {
  const t = useT()
  return (
    <div className="ds-lang" role="group" aria-label={t('langue.langue')}>
      <button type="button" lang="fr" aria-pressed={lang === 'fr'} onClick={() => onChange('fr')}>
        {t('langue.francais')}
      </button>
      <button type="button" lang="ar" aria-pressed={lang === 'ar'} onClick={() => onChange('ar')}>
        {t('langue.arabe')}
      </button>
    </div>
  )
}
