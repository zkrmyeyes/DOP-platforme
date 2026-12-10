import { useEffect, useMemo, useRef, useState } from 'react'
import type { ComponentType } from 'react'
import { createHashRouter, Outlet, RouterProvider, useLocation, useNavigate, useNavigation } from 'react-router'
import { useAccessibility } from './accessibility'
import { AuthProvider, useAuth } from './auth/AuthContext'
import { liensNavigation } from './auth/navigation'
import { RequireAuth } from './auth/RequireAuth'
import { ClocheNotifications } from './components/ClocheNotifications'
import { ROLE_LABELS } from './auth/roles'
import { ConsentProvider, useConsent } from './consent'
import {
  AccessibilityMenu,
  Alert,
  AppFooter,
  AppHeader,
  Button,
  CookieBanner,
  LanguageSwitch,
  SkipLink,
  Spinner,
} from './design-system'
import type { FooterColumn, NavLink } from './design-system'
import { LangContext, useLang, useT } from './i18n'
import type { Lang } from './i18n'
import type { Role } from './api/types'
import ErrorPage from './pages/ErrorPage'

// Routage (S81 / DODP-95) : React Router, en mode « hash » (#/connexion). Changer de page ne recharge jamais le
// document : le jeton d'accès, gardé en mémoire et jamais dans le stockage du navigateur (S42), survit à la
// navigation, et les liens <a href="#/..."> du design system restent valables sans dépendre du routeur.
// Chaque page est chargée à la demande (lazy) : un fichier JavaScript par page.
type PageModule = { default: ComponentType }
const page = (load: () => Promise<PageModule>) => async () => ({ Component: (await load()).default })

const routes = [
  {
    element: <Shell />,
    errorElement: <ErrorPage />,          // panne de l'enveloppe elle-même : page d'erreur seule
    children: [
      {
        errorElement: <ErrorPage />,      // panne d'une page : en-tête et pied de page restent affichés
        children: [
          { index: true, lazy: page(() => import('./pages/Home')) },
          // S43 : espaces réservés à un rôle (connexion exigée, sinon « accès refusé »)
          {
            element: <EspaceProtege roles={['DECLARANT']} />,
            children: [
              { path: 'espace-declarant', lazy: page(() => import('./pages/Declarant')) },
              { path: 'declarations', lazy: page(() => import('./pages/MesDeclarations')) },
              { path: 'declarations/:id', lazy: page(() => import('./pages/declaration/FormulaireDeclaration')) },
            ],
          },
          {
            element: <EspaceProtege roles={['MAGISTRAT']} />,
            children: [
              { path: 'dossiers', lazy: page(() => import('./pages/magistrat/Dossiers')) },
              { path: 'dossiers/:id', lazy: page(() => import('./pages/magistrat/DossierDetail')) },
            ],
          },
          {
            element: <EspaceProtege roles={['AUTORITE_TUTELLE']} />,
            children: [{ path: 'assujettis', lazy: page(() => import('./pages/Assujettis')) }],
          },
          {
            element: <EspaceProtege roles={['AUTORITE_TUTELLE', 'MAGISTRAT']} />,
            children: [{ path: 'tableau-de-bord', lazy: page(() => import('./pages/TableauDeBord')) }],
          },
          {
            element: <EspaceProtege roles={['ADMIN']} />,
            children: [
              { path: 'comptes', lazy: page(() => import('./pages/admin/Comptes')) },
              { path: 'journal-audit', lazy: page(() => import('./pages/admin/JournalAudit')) },
            ],
          },
          {
            element: <EspaceProtege roles={['DECLARANT', 'AUTORITE_TUTELLE', 'MAGISTRAT', 'ADMIN']} />,
            children: [{ path: 'notifications', lazy: page(() => import('./pages/notifications/Notifications')) }],
          },
          { path: 'connexion', lazy: page(() => import('./pages/Login')) },
          { path: 'inscription', lazy: page(() => import('./pages/Register')) },
          { path: 'mot-de-passe-oublie', lazy: page(() => import('./pages/MotDePasseOublie')) },
          { path: 'reinitialisation', lazy: page(() => import('./pages/Reinitialisation')) },
          { path: 'aide', lazy: page(() => import('./pages/Aide')) },
          { path: 'mentions-legales', lazy: page(() => import('./pages/Mentions')) },
          { path: 'confidentialite', lazy: page(() => import('./pages/Confidentialite')) },
          { path: 'conditions', lazy: page(() => import('./pages/Conditions')) },
          { path: 'cookies', lazy: page(() => import('./pages/Cookies')) },
          { path: 'licences', lazy: page(() => import('./pages/Licences')) },
          { path: 'desabonnement', lazy: page(() => import('./pages/Desabonnement')) },
          { path: 'suppression-donnees', lazy: page(() => import('./pages/SuppressionDonnees')) },
          { path: '*', lazy: page(() => import('./pages/NotFound')) },
        ],
      },
    ],
  },
]

const router = createHashRouter(routes)

function EspaceProtege({ roles }: { roles: readonly Role[] }) {
  return (
    <RequireAuth roles={roles}>
      <Outlet />
    </RequireAuth>
  )
}

function Shell() {
  const t = useT()
  const { lang, setLang } = useLang()
  const { pathname: path } = useLocation()
  const navigation = useNavigation()
  const navigate = useNavigate()
  const { session, notice, signOut, clearNotice } = useAuth()
  const consent = useConsent()
  const a11y = useAccessibility(consent.choice === 'accepted')
  const contentRef = useRef<HTMLDivElement>(null)
  const previousPath = useRef(path)

  // Après un changement de page, retour en haut et focus sur le contenu : les utilisateurs du clavier et des
  // lecteurs d'écran ne restent pas bloqués dans le menu.
  useEffect(() => {
    if (previousPath.current !== path) {
      window.scrollTo(0, 0)
      contentRef.current?.focus({ preventScroll: true })
      previousPath.current = path
    }
  }, [path])

  const links: NavLink[] = liensNavigation(session, t)

  function seDeconnecter() {
    signOut('logout')
    navigate('/', { replace: true })
  }

  const account = session && (
    <>
      <ClocheNotifications page={path} libelle={t('notifications')} nonLuesLibelle={t('notificationsNonLues')} />
      <span className="ds-header__user">
        <span className="ds-header__email">{session.email}</span>
        <span className="ds-header__role">{ROLE_LABELS[session.role]}</span>
      </span>
      <Button variant="secondary" onClick={seDeconnecter}>
        {t('logout')}
      </Button>
    </>
  )
  const columns: FooterColumn[] = [
    { title: t('footerUseful'), items: links.slice(0, 3) },
    {
      title: t('footerInfo'),
      items: [
        { href: '#/aide', label: t('footerHelp') },
        { href: '#/mentions-legales', label: t('footerLegal') },
        { href: '#/confidentialite', label: t('footerPrivacy') },
        { href: '#/conditions', label: t('footerTerms') },
        { href: '#/cookies', label: t('footerCookies') },
        { href: '#/licences', label: t('footerLicenses') },
      ],
    },
    {
      title: t('footerMyData'),
      items: [
        { href: '#/desabonnement', label: t('footerUnsubscribe') },
        { href: '#/suppression-donnees', label: t('footerDeletion') },
        { label: t('footerManageCookies'), onClick: consent.reopen },
      ],
    },
  ]

  return (
    <>
      <SkipLink href={`#${path}`} onActivate={() => contentRef.current?.focus()}>
        {t('skip')}
      </SkipLink>
      {consent.bannerOpen && (
        <CookieBanner
          labels={{
            title: t('cookieTitle'),
            text: t('cookieText'),
            accept: t('cookieAccept'),
            refuse: t('cookieRefuse'),
            more: t('cookieMore'),
          }}
          policyHref="#/cookies"
          onAccept={consent.accept}
          onRefuse={consent.refuse}
        />
      )}
      <AppHeader
        links={links}
        current={`#${path}`}
        utilityMessage={t('utility')}
        tagline={t('tagline')}
        languageSwitch={<LanguageSwitch lang={lang} onChange={setLang} />}
        account={account}
      />
      {notice && path !== '/connexion' && (
        <div className="ds-container ds-notice">
          <Alert tone="warning">
            {notice} <a href="#/connexion" onClick={clearNotice}>{t('navLogin')}</a>
          </Alert>
        </div>
      )}
      {navigation.state === 'loading' && (
        <div className="ds-route-loading">
          <Spinner label={t('loading')} />
        </div>
      )}
      <div id="contenu" ref={contentRef} tabIndex={-1} className="ds-content">
        <Outlet />
      </div>
      <AppFooter about={t('footerAbout')} columns={columns} note={t('footerNote')} />
      <AccessibilityMenu
        labels={{
          title: t('a11yTitle'),
          open: t('a11yOpen'),
          textSize: t('a11yTextSize'),
          contrast: t('a11yContrast'),
          reset: t('a11yReset'),
          help: t('help'),
        }}
        helpHref="#/aide"
        size={a11y.size}
        contrast={a11y.contrast}
        onSizeChange={a11y.setSize}
        onContrastChange={a11y.setContrast}
        onReset={a11y.reset}
      />
    </>
  )
}

function App() {
  const [lang, setLang] = useState<Lang>('fr')

  // L'arabe s'écrit de droite à gauche : on met à jour la langue et le sens de lecture du document.
  useEffect(() => {
    document.documentElement.lang = lang
    document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr'
  }, [lang])

  const value = useMemo(() => ({ lang, setLang }), [lang])

  return (
    <ConsentProvider>
      <LangContext.Provider value={value}>
        <AuthProvider>
          <RouterProvider router={router} />
        </AuthProvider>
      </LangContext.Provider>
    </ConsentProvider>
  )
}

export default App
