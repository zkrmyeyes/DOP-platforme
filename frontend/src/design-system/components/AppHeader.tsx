import type { ReactNode } from 'react'
import { LogoMark } from './LogoMark'
import { useT } from '../../i18n'

export interface NavLink {
  href: string
  label: string
}

interface AppHeaderProps {
  links?: NavLink[]
  /** href du lien actif (marqué avec aria-current). */
  current?: string
  utilityMessage?: string
  tagline?: string
  /** Emplacement du sélecteur de langue, à droite de la barre utilitaire. */
  languageSwitch?: ReactNode
  /** Emplacement du compte connecté (nom, déconnexion), à droite de la navigation. */
  account?: ReactNode
}

// En-tête commun : barre utilitaire (précise le statut du projet), identité de la plateforme, navigation.
// Aucun emblème ni logo d'institution : la plateforme ne représente pas un organisme officiel.
export function AppHeader({
  links = [],
  current,
  utilityMessage,
  tagline,
  languageSwitch,
  account,
}: AppHeaderProps) {
  const t = useT()
  return (
    <>
      <div className="ds-utility">
        <div className="ds-utility__inner">
          <p>{utilityMessage ?? t('entete.bandeau')}</p>
          {languageSwitch}
        </div>
      </div>
      <header className="ds-header">
        <div className="ds-header__inner">
          <a className="ds-header__brand" href={links[0]?.href ?? '/'}>
            <LogoMark className="ds-header__logo" />
            <span>
              <span className="ds-header__name">{t('entete.dopPlatform')}</span>
              <span className="ds-header__tag">{tagline ?? t('entete.slogan')}</span>
            </span>
          </a>
          {links.length > 0 && (
            <nav className="ds-nav" aria-label={t('entete.navigationPrincipale')}>
              {links.map((link) => (
                <a key={link.href} href={link.href} aria-current={link.href === current ? 'page' : undefined}>
                  {link.label}
                </a>
              ))}
            </nav>
          )}
          {account && <div className="ds-header__account">{account}</div>}
        </div>
      </header>
    </>
  )
}
