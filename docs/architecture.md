# Architecture technique (S76, livrable 4)

Ce document décrit comment la plateforme DOP est construite : ses services, les flux entre eux et la sécurité de
bout en bout. Il s'adresse à l'équipe, à l'enseignant et à qui doit l'exploiter. Pour l'installer :
[guide-deploiement.md](guide-deploiement.md). Pour le détail UML (cas d'utilisation, classes, séquences) :
[uml/README.md](uml/README.md).

> Démonstrateur académique inspiré de la loi 54-06, données synthétiques uniquement. Les administrations (DGI,
> ANCFCC, NARSA) sont simulées.

## 1. Vue d'ensemble

La plateforme est un ensemble de **microservices** lancés par docker compose sur une seule machine : 13 services
(12 en Java 21 et Spring Boot 3.5, un en Python), une interface React, PostgreSQL, RabbitMQ, Redis et une tâche qui
crée les certificats. Le code est un dépôt unique, un module Maven par service (ADR-0001).

![Déploiement docker compose : réseaux, ports et volumes](uml/svg/12-deploiement.svg)

Principes :

- **Un seul point d'entrée.** Seuls l'interface (port 3000) et la gateway (port 8443) publient un port, en HTTPS
  TLS 1.3 uniquement. Tous les autres conteneurs sont sur le réseau interne `dop-net`, sans port publié ni accès à
  Internet (ADR-0006).
- **Un domaine métier par service, une base par service.** Aucun service ne lit la base d'un autre ; chacun a son
  compte PostgreSQL et son schéma versionné par Flyway.
- **Trois sortes de flux** : les requêtes des utilisateurs passent par la gateway avec leur jeton ; les appels entre
  services sont rares et authentifiés ; tout ce qui suit un dépôt passe par des événements RabbitMQ, envoyés de façon
  fiable (table d'envoi) et retentés avant d'aller en lettre morte.
- **Sécurité en profondeur**, de la bordure réseau jusqu'aux champs chiffrés en base, et vérifiée à chaque pull
  request par 13 contrôles bloquants (section 6).
- **Configuration versionnée sans secret.** Les services lisent leur configuration dans `config-service`
  (`config-repo/`) et s'inscrivent dans l'annuaire `discovery-service` ; les secrets ne sont que dans `.env`
  (ADR-0007).

## 2. Services

| Service | Technologie | Responsabilité | Données | Accès |
|---|---|---|---|---|
| `api-gateway` | Spring Cloud Gateway (WebFlux) | Point d'entrée : TLS 1.3, routage vers les services de l'annuaire (`lb://`), rate limiting par adresse IP, 404 sur tout chemin `interne`, 503 avec `Retry-After` si un service est arrêté | compteurs dans Redis | publié, 8443 |
| `discovery-service` | Spring Cloud Netflix Eureka | Annuaire des services (compte `eureka`) | en mémoire | `dop-net` |
| `config-service` | Spring Cloud Config, dossier natif | Sert `config-repo/`, monté en lecture seule et sans secret (compte `config`) | fichiers versionnés | `dop-net` |
| `auth-service` | Spring Boot, Spring Security | Comptes et rôles, mots de passe BCrypt, double authentification TOTP, jetons JWT signés HS256 (15 min), réinitialisation, compte administrateur initial | base `auth` | `/auth` |
| `assujettis-service` | Spring Boot | Listes nominatives d'agents (import CSV, validation par l'autorité de tutelle), vérification d'un agent, conformité des dépôts et tableau de bord, rappels de déclaration initiale | base `assujettis` | `/assujettis` |
| `declaration-service` | Spring Boot | Déclarations : brouillon, sections, dépôt, lecture par le magistrat du ressort, contenu interne pour le rapprochement ; données sensibles chiffrées | base `declaration` | `/declarations` |
| `document-service` | Spring Boot | Pièces justificatives (type reconnu par signature, 5 Mo, chiffrées) et récépissé PDF signé (PAdES) | base `document` | `/document` |
| `workflow-service` | Spring Boot | Dossiers de suivi : examen, observations et réponses, mise en demeure automatique, parquet, clôture ; écarts et score de risque ; paramètres légaux | base `workflow` | `/workflow` |
| `reconciliation-service` | Spring Boot | Rapprochement de chaque dépôt avec les fiches simulées de la DGI, de l'ANCFCC et de la NARSA ; indicateurs de risque ; aucun point d'entrée public | sans état | consommateur RabbitMQ |
| `notification-service` | Spring Boot | Notifications dans l'application, courriels (désactivés par défaut), rappels d'échéance | base `notification` | `/notification` |
| `audit-service` | Spring Boot | Journal des accès immuable (chaîne SHA-256), consultation et vérification par l'administrateur | base `audit` | `/audit` |
| `reporting-service` | Spring Boot | Squelette : démarre et s'inscrit, sans fonction métier. Le tableau de bord de conformité (S74) est servi par `assujettis-service` | aucune | `/reporting` |
| `scoring-service` | Python 3.12, FastAPI, scikit-learn | Score de risque de 0 à 100 et ses facteurs : régression logistique réentraînée au démarrage sur des profils synthétiques (ADR-0009) | aucune | interne seulement |
| `frontend` | React 18, TypeScript, Vite, servi par nginx | Interface ; relaie `/api` vers la gateway en TLS 1.3 en vérifiant son certificat ; jeton gardé en mémoire | aucune | publié, 3000 |
| `postgres` | PostgreSQL 17 | Une base et un compte par service (7 bases), créés au premier démarrage | volume `postgres-data` | `dop-net` |
| `rabbitmq` | RabbitMQ 4.4 | Événements métier et journal des accès, une file de lettres mortes par file | volume `rabbitmq-data` | `dop-net` |
| `redis` | Redis 7 | Compteurs du rate limiting de la gateway | aucune persistance | `dop-net` |
| `tls-init` | tâche ponctuelle | Autorité de test et certificats de la gateway et de l'interface, au premier démarrage ; clé de l'autorité détruite après usage | volume `dop-tls` | terminée |

Routes de la gateway : `/auth`, `/assujettis`, `/declarations` et `/audit` sont transmis tels quels ; `/document`,
`/workflow`, `/notification`, `/reconciliation`, `/reporting` et `/scoring` perdent leur préfixe (`StripPrefix`).
Détail : `config-repo/api-gateway.yml`.

## 3. Flux

### 3.1 Requêtes des utilisateurs

Navigateur → `frontend` (nginx, TLS 1.3) → `/api` → `api-gateway` (TLS 1.3, rate limiting, filtre des chemins
internes) → service, en HTTP sur `dop-net`. La gateway ne lit pas le jeton : **chaque service vérifie lui-même** le
JWT (signature HS256 avec `JWT_SECRET`, expiration, rôle, et ressort pour le magistrat). Les scripts et la CI
appellent directement la gateway sur le port 8443.

Connexion : `POST /auth/login` donne un jeton d'accès, ou un jeton intermédiaire si la double authentification est
demandée (`POST /auth/mfa/verify`) ou doit être activée (magistrats et administrateurs). Les jetons intermédiaires
n'ouvrent aucun service. Détails : [securite.md](securite.md), section « Double authentification ».

### 3.2 Dépôt d'une déclaration et traitements qui suivent

1. **Synchrone.** Le déclarant dépose (`POST /declarations/{id}/soumission`). `declaration-service` vérifie que
   l'agent figure sur une liste validée (appel à `assujettis-service` avec le jeton de l'utilisateur), fige la
   déclaration et écrit l'événement `declaration.soumise` dans sa **table d'envoi**, dans la même transaction.
2. **Relais.** Un relais publie la table d'envoi dans RabbitMQ : rien n'est perdu si le broker est arrêté.
3. **Asynchrone, en parallèle** : `document-service` génère le récépissé signé ; `workflow-service` ouvre le dossier
   de suivi au ressort de l'agent ; `assujettis-service` note le dépôt pour la conformité ; `notification-service`
   confirme le dépôt au déclarant ; `reconciliation-service` rapproche la déclaration des fiches des administrations,
   obtient le score de `scoring-service` et remet le résultat à `workflow-service`.
4. **Pannes.** Un traitement en échec est retenté (6 essais pour le rapprochement), puis part dans la file de lettres
   mortes : aucun message n'est perdu en silence.

Diagramme de séquence : [uml/README.md](uml/README.md#3-séquences) (diagramme 9). Contrats des événements :
[evenements.md](evenements.md). Rapprochement et score : [rapprochement.md](rapprochement.md),
[score-risque.md](score-risque.md).

### 3.3 Contrôle par le magistrat

Le magistrat se connecte avec sa double authentification, liste les dossiers de **son ressort** (triables par score
de risque), ouvre l'examen, lit la déclaration et les pièces, qualifie chaque écart (faux positif ou confirmé), puis
clôt le dossier ou émet une observation. Sans réponse dans le délai légal, une tâche planifiée quotidienne met le
déclarant en demeure ; après le délai de régularisation, le magistrat peut transmettre au parquet. Diagrammes 10
(séquence) et 11 (états du dossier) : [uml/README.md](uml/README.md). Règles : [workflow.md](workflow.md).

### 3.4 Tableau des flux

| De | Vers | Protocole | Authentification | Contenu |
|---|---|---|---|---|
| navigateur | `frontend` | HTTPS TLS 1.3, port 3000 | aucune (pages statiques) | interface |
| `frontend`, scripts | `api-gateway` | HTTPS TLS 1.3, port 8443 | JWT de l'utilisateur, transmis | toutes les API publiques |
| `api-gateway` | services | HTTP sur `dop-net` | JWT vérifié par le service appelé | requête de l'utilisateur |
| `declaration-service` | `assujettis-service` | HTTP sur `dop-net` | JWT de l'utilisateur relayé | l'agent est-il sur une liste validée ? |
| `document-service` | `declaration-service` | HTTP sur `dop-net` | JWT de l'utilisateur relayé | la déclaration lui est-elle accessible ? (avant tout déchiffrement) |
| `reconciliation-service` | `assujettis-service`, `declaration-service`, `scoring-service`, `workflow-service` | HTTP sur `dop-net`, chemins `/interne/**` | compte de service, HTTP Basic (`RECONCILIATION_SERVICE_PASSWORD`) | identité de l'agent, contenu du dépôt, 7 indicateurs chiffrés, résultat du rapprochement |
| services avec journal | `rabbitmq` → `audit-service` | AMQP, file `dop.audit` | compte `RABBITMQ_USER` | entrée de journal (qui, quoi, quand, IP, résultat) |
| `declaration-service`, `workflow-service`, `auth-service`, `assujettis-service` | `rabbitmq` → consommateurs | AMQP, table d'envoi | compte `RABBITMQ_USER` | événements métier, sans contenu sensible |
| services Java | `config-service`, `discovery-service` | HTTP sur `dop-net` | comptes `config` et `eureka` | configuration au démarrage, inscription |
| services avec base | `postgres` | JDBC sur `dop-net` | un compte par base | données du service |

## 4. Sécurité

Chaque couche a sa protection, et une protection contournée laisse les suivantes en place.

| Couche | Mesures | Vérifié par |
|---|---|---|
| Bordure | HTTPS TLS 1.3 uniquement (TLS 1.2 et HTTP refusés), deux ports publiés, rate limiting par adresse IP (HTTP 429), 404 sur tout chemin `interne` quelle que soit son écriture | `TlsTests`, test de fumée, étape TLS de la DAST, OWASP ZAP |
| Réseau | `dop-net` interne : ni port publié ni accès à Internet ; seule la gateway relie les deux réseaux | Conftest, DAST (ports publiés) |
| Identité | mots de passe BCrypt (8 à 72 caractères), double authentification TOTP obligatoire pour magistrats et administrateurs (verrouillage après 5 échecs), jetons courts (15 min), jetons intermédiaires refusés partout, mot de passe provisoire à changer, lien de réinitialisation à usage unique (30 min) | tests JUnit d'auth-service, test de fumée |
| Autorisation | RBAC par rôle et ABAC par ressort ; 404 plutôt que 403 pour ne pas révéler qu'une ressource existe ; l'administrateur n'a accès à aucun contenu métier | matrice rôle × point d'entrée (`MatriceAccesTests`, [rbac-abac.md](rbac-abac.md)), `ConfidentialiteTests` |
| Appels internes | compte de service en HTTP Basic (haché en BCrypt au démarrage), sans session, jamais routé par la gateway ; aucun jeton d'utilisateur n'ouvre `/interne/**` | `MatriceAccesTests`, test de fumée |
| Données | AES-256-GCM, une clé par service (`*_ENCRYPTION_KEY`) : montants et adresses des déclarations, pièces et récépissés, observations et motifs, facteurs du score, secrets TOTP ; une base et un compte par service | tests JUnit, DAST (aucun accès croisé entre bases) |
| Journal | chaque accès, refusé ou non, tracé avec l'IP ; journal en ajout seul, chaîné par SHA-256, vérifiable (`GET /audit/events/verify`) | tests d'audit-service, test de fumée |
| Secrets | `.env` hors du dépôt, généré par `scripts/generer-env.py` (aucune valeur affichée) ; `config-repo/` sans secret ; certificats générés au démarrage, jamais versionnés | Gitleaks, `ConfigRepoSansSecretTests`, DAST (aucune valeur du `.env` servie par la configuration) |
| Conteneurs | utilisateur non root (sauf Redis), images de base à version explicite (jamais `latest`), healthchecks, configuration montée en lecture seule | Conftest, Trivy config, DAST (aucun conteneur root) |
| Dépendances | versions figées (Maven, npm, verrou Python avec empreintes SHA-256) ; exceptions datées et justifiées | OWASP Dependency-Check, Trivy, Dependabot |

Détails, risques acceptés et procédures : [securite.md](securite.md), [tls.md](tls.md),
[secrets-management.md](secrets-management.md), [rbac-abac.md](rbac-abac.md).

## 5. Données, configuration et résilience

- **Bases** : une base PostgreSQL par service avec son propre compte ; schéma créé et migré par Flyway au démarrage
  du service ; tests sur H2. Voir [bases-de-donnees.md](bases-de-donnees.md).
- **Configuration** : `config-repo/` (adresses, routes, réglages) servi par `config-service` ; secrets en
  `${VARIABLES}` résolues par chaque service avec `.env`. Voir
  [configuration-centralisee.md](configuration-centralisee.md).
- **Paramètres légaux** (délais de la loi 54-06) : modifiables par l'administrateur, tracés dans le journal. Voir
  [parametres-legaux.md](parametres-legaux.md).
- **Résilience** : healthcheck et redémarrage automatique de chaque conteneur ; un service arrêté ne bloque que ses
  propres routes (503) ; événements gardés dans les tables d'envoi si RabbitMQ est arrêté ; registre gardé par la
  gateway si l'annuaire est arrêté. `scripts/test-resilience.sh` provoque ces pannes à chaque pull request. Voir
  [resilience.md](resilience.md).

## 6. Chaîne CI/CD (DevSecOps)

Toute modification arrive par une pull request vers `develop`, puis de `develop` vers `main`. Treize contrôles
bloquants s'enchaînent : compilation et tests (Java, Python, interface, scripts), SonarCloud (qualité et sécurité du
code), Dependency-Check et Trivy (dépendances et images), Gitleaks (secrets), Trivy config et actionlint
(infrastructure), Conftest (politiques), puis la DAST : la plateforme complète est démarrée dans le runner avec un
`.env` généré, testée (fumée, TLS, bases, annuaire, pannes, données synthétiques) et analysée par OWASP ZAP.

Seuils, workflows et règles de branche : [ci-cd.md](ci-cd.md) et le [README](../README.md#règles-de-contribution-et-quality-gates-s55).

## 7. Décisions d'architecture

| ADR | Décision |
|---|---|
| [0001](decisions/0001-monorepo-multimodule.md) | Dépôt unique, un module Maven par service |
| [0002](decisions/0002-frontend-react-vite.md) | Interface en React 18, TypeScript et Vite |
| [0003](decisions/0003-design-system-brief.md) | Design system de l'interface |
| [0004](decisions/0004-conformite-donnees-front.md) | Données personnelles côté interface |
| [0005](decisions/0005-routage-frontend.md) | Routage de l'interface |
| [0006](decisions/0006-tls-bordure-reseau-isole.md) | TLS 1.3 en bordure, réseau isolé entre les services |
| [0007](decisions/0007-annuaire-et-configuration-centralisee.md) | Annuaire Eureka et configuration centralisée sans secret |
| [0008](decisions/0008-rapprochement-asynchrone-et-appels-internes.md) | Rapprochement asynchrone et appels internes authentifiés |
| [0009](decisions/0009-score-de-risque-explicable.md) | Score de risque explicable (modèle linéaire) calculé avec le rapprochement |
| [0010](decisions/0010-journal-audit-immuable.md) | Journal d'audit immuable, chaîné par SHA-256 |
| [0011](decisions/0011-controles-bloquants-et-regles-de-branche.md) | Contrôles bloquants et règles de branche |
| [0012](decisions/0012-exploitation-docker-compose-et-perspectives.md) | Exploitation par Docker Compose, perspectives d'industrialisation |

## 8. Limites connues et pistes

- **Démonstrateur sur une machine** : docker compose, une instance par service. Pas de Kubernetes, pas de
  supervision (Prometheus, Grafana), pas de déploiement continu : l'hébergement de la CD (S56) reste à choisir.
- **Entre les services, HTTP en clair** sur le réseau isolé `dop-net` (ADR-0006) ; un maillage mTLS serait l'étape
  suivante pour un déploiement réel.
- **Certificats de test** (autorité locale) et certificat de signature des récépissés éphémère par défaut ; en
  production, une autorité reconnue et un horodatage qualifié.
- **Jetons sans révocation** : un jeton reste valable jusqu'à son expiration (15 minutes au plus), même après la
  désactivation du compte.
- **Interface** : pas d'en-tête `Content-Security-Policy` ni HSTS (servie sur `localhost`, voir [tls.md](tls.md)) ;
  OWASP ZAP analyse la gateway, pas l'interface.
- **Journal d'audit** : chaîne non signée et une seule instance supposée (ADR 0010).
- **Spring Boot 3.5** : correctifs open source arrêtés ; risques acceptés et datés dans [securite.md](securite.md),
  migration vers Spring Boot 4 à planifier.
- **Données simulées** : administrations et modèle de score sur des données synthétiques ; le score aide à ordonner
  les contrôles, il ne vaut jamais décision.
- **`reporting-service`** n'est qu'un squelette.
