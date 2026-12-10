# frontend

Interface web de la plateforme DOP : React 18 + TypeScript (strict) + Vite.
Choix documentés dans [`docs/decisions/`](../docs/decisions/) : framework (0002), design system (0003), conformité des données (0004).

L'interface appelle la plateforme par `/api` (relayé vers l'API Gateway). Sans backend, des **maquettes d'API** (MSW) peuvent répondre à sa place pour la connexion, l'inscription, les listes d'assujettis et la page d'accueil de chaque rôle : voir « Maquettes d'API (MSW, S83) ».

Tous les textes de l'interface sont dans un fichier de traductions (`src/i18n/fr.ts`), avec une traduction arabe partielle : voir « Accessibilité et traductions (S85) ».

## Prérequis

- Node 22.12+ (Node 22 en CI et dans le Dockerfile ; MSW 3, utilisé par les maquettes d'API, l'exige ; Node 20 n'est plus maintenu)
- Pour que le test de santé réponde en local : la plateforme démarrée (`docker compose up -d`), dont l'API Gateway
  écoute en HTTPS sur `localhost:8443` (S57). Node doit faire confiance à l'autorité de test : `scripts/tls-ca.sh`
  (à la racine du dépôt) puis `NODE_EXTRA_CA_CERTS=../infra/tls/ca.crt npm run dev`
  (PowerShell : `$env:NODE_EXTRA_CA_CERTS = "..\infra\tls\ca.crt"; npm run dev`). Voir `docs/tls.md`.

## Commandes

```bash
npm install      # installe les dépendances (npm ci pour une installation reproductible)
npm run dev      # serveur de développement sur http://localhost:5173
VITE_USE_MOCKS=true npm run dev   # idem, avec les maquettes d'API à la place du backend (S83)
npm run build    # vérification TypeScript puis build de production dans dist/
npm run lint     # ESLint : règles TypeScript, hooks React, accessibilité du JSX (aucun avertissement toléré)
npm test         # Vitest + Testing Library (composants, design system, client API)
npm audit --audit-level=high   # vulnérabilités HIGH ou CRITICAL des dépendances
npm run accessibilite           # audit d'accessibilité dans Chrome (S85), serveur de dév. lancé avec les maquettes
```

### Qualité en CI (S84)

Le workflow `frontend.yml` exécute, à chaque pull request vers `main` ou `develop` (vérification exigée, S55) et à
chaque push qui touche `frontend/` : `npm run lint`, `npm test`,
`npm run build`, l'audit d'accessibilité (S85) puis `npm audit --audit-level=high`. Une erreur ESLint, un test en
échec, une erreur de types, une page sous le seuil d'accessibilité ou une vulnérabilité HIGH ou CRITICAL fait échouer
la CI, de même que des maquettes d'API retrouvées dans le build de production (S83). Le rapport Lighthouse est joint à
chaque exécution (artefact `accessibilite-lighthouse`).

- ESLint (`eslint.config.js`) : `@eslint/js` et `typescript-eslint` (recommandés), `eslint-plugin-react-hooks`
  (règles des hooks et du compilateur React), `eslint-plugin-jsx-a11y-x` (accessibilité du JSX, version de
  `eslint-plugin-jsx-a11y` maintenue par eslint-community pour ESLint 10). Une exception se justifie sur la ligne
  (`eslint-disable-next-line règle -- raison`) ; une exception devenue inutile est elle-même une erreur.
- TypeScript : `tsc` est TypeScript 7 (paquet `@typescript/native`). typescript-eslint a encore besoin de l'API
  JavaScript de TypeScript 6 : le paquet `typescript` pointe donc vers `@typescript/typescript6`, comme le recommande
  l'annonce de TypeScript 7. Les deux alias pourront fusionner quand typescript-eslint gérera TypeScript 7.
- Tests : `src/design-system/designSystem.test.tsx` (boutons, champs et erreurs reliés, alertes, modale, fil
  d'Ariane, lien d'évitement, menu d'accessibilité, cookies), `src/api/client.test.ts` (jeton, en-têtes, délai,
  traduction des erreurs HTTP en messages français), plus les tests des pages. Assertions DOM :
  `@testing-library/jest-dom`.

## Pages (maquettes)

Routage React Router en mode hash (`#/...`), une page chargée à la demande par adresse, page 404 et page d'erreur (S81, voir `docs/decisions/0005-routage-frontend.md`). Le guide de style est sur `/ui`.

| Adresse | Page |
|---|---|
| `#/` | Accueil |
| `#/espace-declarant` | Espace déclarant (situation, échéances) |
| `#/assujettis` | Liste des assujettis (recherche, filtre) |
| `#/connexion`, `#/inscription` | Connexion, inscription (consentements et âge) |
| `#/aide`, `#/mentions-legales` | Aide et FAQ, mentions légales |
| `#/confidentialite`, `#/conditions`, `#/cookies` | Politique de confidentialité, conditions d'utilisation, cookies |
| `#/licences` | Licences et crédits (polices, images) |
| `#/desabonnement` | Se désabonner des e-mails |
| `#/suppression-donnees` | Demande de suppression des données |

Les textes juridiques sont des **textes de maquette** à compléter et valider par l'équipe avant toute mise en ligne.

## Structure

```
frontend/
├── index.html            # point d'entrée HTML (icône d'onglet)
├── public/               # fichiers servis tels quels : logo, licences des polices
├── vite.config.ts        # config Vite (plugin React + proxy /api)
├── tsconfig.json         # TypeScript en mode strict
├── nginx.conf            # config nginx de l'image Docker (HTTPS TLS 1.3, proxy /api + fallback SPA)
├── Dockerfile            # build Node 22, puis nginx non-root sur le port 8443 (HTTPS)
├── scripts/accessibilite.mjs  # audit d'accessibilité (S85) : Lighthouse, clavier, 360 à 1440 px
└── src/
    ├── main.tsx          # monte l'application (/ui = guide de style)
    ├── App.tsx           # navigation, en-tête, pied de page, bannière de cookies
    ├── consent.tsx       # consentement au stockage non essentiel
    ├── accessibility.ts  # préférences d'affichage (taille du texte, contraste)
    ├── i18n/             # traductions (S85) : fr.ts (catalogue de référence), ar.ts (arabe partiel), index.tsx
    ├── api/              # couche d'accès à l'API (seul endroit qui connaît /api)
    ├── design-system/    # tokens CSS, composants, polices, motifs
    ├── mocks/            # maquettes d'API (MSW), développement seulement (S83)
    └── pages/            # pages
```

## Maquettes d'API (MSW, S83)

Pour travailler sur le front sans démarrer le backend, des maquettes d'API ([Mock Service Worker](https://mswjs.io))
répondent à la place de la plateforme pour la connexion (`POST /auth/login`), l'inscription (`POST /auth/register`)
et les assujettis (`GET /assujettis`, ainsi que l'indicateur de conformité, l'historique des listes et le tableau de
bord), plus la cloche des notifications (aucune notification). Depuis S85, la page d'accueil de chaque rôle s'affiche
aussi, en lecture : situation et déclarations du déclarant (`GET /assujettis/me/verification`, `GET /declarations`),
dossiers du magistrat (`GET /workflow/dossiers`), comptes et journal d'audit de l'administrateur (`GET /auth/users`,
`GET /audit/events`, `GET /audit/events/verify`). Les autres appels partent vers le vrai backend s'il tourne ; la
console du navigateur signale chaque appel d'API sans maquette.

```bash
VITE_USE_MOCKS=true npm run dev
# PowerShell : $env:VITE_USE_MOCKS = "true"; npm run dev
# ou VITE_USE_MOCKS=true dans frontend/.env.development.local (ignoré par Git)
```

| Compte de démonstration | Rôle |
|---|---|
| `declarant@dop-demo.test` | déclarant : situation (échéance proche), une déclaration déposée et un brouillon |
| `tutelle@dop-demo.test` | autorité de tutelle : liste des assujettis, tableau de bord |
| `magistrat@dop-demo.test` | magistrat du ressort `CRC_RABAT` : dossiers et tableau de bord de sa juridiction |
| `admin@dop-demo.test` | administrateur : comptes (inscriptions comprises) et journal d'audit chaîné |

Mot de passe : `Maquette-2026`, propre aux maquettes (le vrai auth-service ne connaît pas ces comptes). Un compte
inscrit vit jusqu'au rechargement de la page. Les maquettes ne simulent ni le second facteur ni le mot de passe
provisoire, que le vrai auth-service impose (S64, S48).

- **Désactivées par défaut** : sans `VITE_USE_MOCKS=true`, aucun service worker n'est enregistré et tout part vers
  le backend.
- **Absentes du build de production** : `main.tsx` ne charge `src/mocks` que si `import.meta.env.DEV` est vrai, ce que
  Vite remplace par `false` au build ; le service worker n'est servi que par le serveur de développement (plugin
  `msw`, `apply: 'serve'`). La CI construit deux fois (`npm run build`, puis avec `VITE_USE_MOCKS=true`) et vérifie que
  `dist/` ne contient ni `mockServiceWorker.js`, ni code de MSW, ni compte ou donnée de démonstration.
- **Données fictives** : CIN au préfixe `ZZ`, courriels du domaine réservé `dop-demo.test` (RFC 6761), organismes de
  démonstration ; échéances et situations calculées comme assujettis-service (3 mois, seuil de 30 jours) à partir de
  la date du jour, pour montrer chaque cas (à venir, proche, dépassée ; déposée, en attente, en retard).
- Code : `src/mocks/handlers.ts` (mêmes chemins, statuts et messages d'erreur que la gateway et les services),
  `src/mocks/donnees.ts` (données), `src/mocks/browser.ts` (démarrage) ; tests : `src/mocks/maquettes.test.tsx`
  (réponses, règles d'accès par rôle, branchement sur le client de l'API, connexion puis liste à l'écran).

## Appeler l'API

Les composants n'écrivent jamais de `fetch` ni de chemin d'API : ils importent les fonctions de `src/api/endpoints.ts`.
Les erreurs arrivent sous forme d'`ApiError` (`kind` : `network`, `timeout`, `unauthorized`, `forbidden`, `server`, `client`) avec un message prêt à afficher en français.
Le jeton JWT n'est pas géré ici : le contexte d'authentification (ticket S42) le fournit avec `setTokenProvider` et se déconnecte via `setUnauthorizedHandler` en cas de 401.

## Fonctionnement du proxy `/api`

Règle du projet : le front n'appelle **jamais** autre chose que `/api/...`. Le navigateur ne parle donc qu'à une seule origine, ce qui évite toute configuration CORS.

- **Développement** : Vite relaie `/api/xxx` vers `https://localhost:8443/xxx` (API Gateway, TLS 1.3) en retirant le préfixe `/api` (voir `vite.config.ts`) ; le certificat de la gateway est vérifié, d'où `NODE_EXTRA_CA_CERTS` ci-dessus.
- **Production (Docker)** : nginx sert le site en HTTPS (TLS 1.3, port 8443 du conteneur, publié sur 3000), relaie `/api/xxx` vers `https://api-gateway:8443/xxx` en vérifiant le certificat de la gateway (voir `nginx.conf`), et renvoie `index.html` pour toute route inconnue. Le conteneur doit donc être sur le même réseau Docker que la gateway (`dop-edge`) et monter le volume de certificats `dop-tls`.

Exemple : `GET /api/actuator/health` atteint `GET /actuator/health` sur l'API Gateway.

## Données personnelles et conformité

- **Pas de donnée inutile** : l'inscription ne demande que l'e-mail et le mot de passe. L'âge (18 ans ou plus) s'atteste par une case à cocher, sans date de naissance.
- **Consentements** : aucune case n'est cochée par défaut. L'inscription exige l'acceptation des conditions et de la politique de confidentialité ; les rappels par e-mail sont facultatifs.
- **Stockage navigateur** : voir la page `#/cookies`. Aucun suivi, aucune mesure d'audience, aucun service tiers (les polices sont hébergées avec le site). La mémorisation des préférences d'affichage n'a lieu qu'avec le consentement de l'utilisateur ; le jeton de connexion reste en mémoire, jamais dans le navigateur.
- **Droits** : pages de désabonnement et de suppression de données.

### À prévoir côté backend (maquettes non reliées)

Ces écrans n'ont pas encore d'endpoint correspondant :

- désabonnement des e-mails (lien présent dans chaque e-mail envoyé par `notification-service`) ;
- demande de suppression des données (avec les règles de conservation légales) ;
- enregistrement du consentement aux e-mails.

## Accessibilité et traductions (S85)

Lien d'évitement, focus visible, navigation complète au clavier (le focus passe au contenu à chaque changement de page,
Échap ferme le menu d'accessibilité), contrastes contrôlés WCAG 2.1 AA, menu flottant (taille du texte, contraste
élevé), icônes décoratives masquées aux lecteurs d'écran, tableaux défilables au clavier (région nommée par leur
légende), titres sans saut de niveau.

**Audit automatique** (`scripts/accessibilite.mjs`, en CI à chaque pull request) : dans Chrome, contre le serveur de
développement avec les maquettes d'API, 26 pages (pages publiques, trois d'entre elles en arabe, et les pages de
chaque rôle après connexion par le formulaire) :

- score d'accessibilité Lighthouse (axe-core) d'au moins 90, mesuré à 1440 et à 360 px de large ;
- aucun débordement horizontal à 360, 768, 1024 et 1440 px ;
- parcours au clavier : chaque élément atteint par Tab est visible et porte un indicateur de focus.

```bash
VITE_USE_MOCKS=true npm run dev          # premier terminal
npm run accessibilite                    # second terminal ; options : --url, --seuil, --rapport, --chrome
```

Le navigateur est `/usr/bin/google-chrome` par défaut (variable `CHROME_PATH` ou option `--chrome` pour un autre
Chrome ou Chromium). Résultat actuel : 100 sur 100 pour les 26 pages, aux deux largeurs.

**Traductions** : aucun texte n'est écrit dans les composants. Ils sont tous dans `src/i18n/fr.ts`, un espace de noms
par écran (`connexion.seConnecter`, `libelles.role.ADMIN`...), et un composant les lit avec `const t = useT()`, puis
`t('connexion.seConnecter')` ou `t('comptes.compteReactive', { email })` pour un texte avec paramètre. Une phrase qui
contient un lien ou une mise en valeur reste entière (`Pas encore de compte ? <0>Créer un compte</0>`, rendue par
`riche()`), pour que le traducteur puisse changer l'ordre des mots.

- `src/i18n/ar.ts` traduit en arabe l'en-tête, le pied de page, le menu d'accessibilité, la bannière de cookies,
  l'accueil, la connexion et les messages d'erreur de l'API. Une clé absente s'affiche en français, isolée pour
  garder son sens de lecture dans la page écrite de droite à gauche ; les chiffres et les cellules de tableau gardent
  aussi le leur. Textes arabes à faire relire par un locuteur natif.
- Ajouter une langue : un fichier sur le modèle de `ar.ts` (type `CataloguePartiel`, vérifié par TypeScript), une
  entrée dans `CATALOGUES` (`src/i18n/index.tsx`) et un bouton dans le sélecteur de langue.
- Tests (`src/i18n/`) : aucun texte affichable écrit en dur hors du catalogue (lecture du code source de chaque page
  et composant), chaque clé du catalogue utilisée, clés et paramètres de l'arabe identiques à ceux du français, repli
  sur le français, paramètres, texte riche, changement de langue à l'écran.

## Licences

Polices : Amiri et IBM Plex Sans Arabic, sous SIL Open Font License 1.1 (textes dans `public/licenses/`). Voir la page `#/licences` pour le détail, y compris le statut du logo (généré par IA, conditions d'usage de l'outil à vérifier avant publication).
