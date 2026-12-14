# DOP Platform - Déclaration Obligatoire du Patrimoine

> **Démonstrateur académique** inspiré de la loi 54-06. Ce n'est pas un système officiel de la Cour des comptes. Données de test synthétiques uniquement.

Projet  DevSecOps - cycle ingénieur, filière Cybersécurité. Architecture microservices Java / Spring Boot (+ un service Python pour le scoring).

- **Installer la plateforme** : [guide de déploiement pas à pas](docs/guide-deploiement.md) (S76).
- **Comprendre comment elle est construite** : [architecture technique](docs/architecture.md) (services, flux, sécurité)
  et [dossier de conception UML](docs/uml/README.md) (S75).

## Structure du dépôt

| Dossier | Port | Rôle |
|---|---|---|
| `api-gateway` | 8443 | Point d'entrée unique (HTTPS, TLS 1.3), routage vers les services de l'annuaire, rate limiting ; 8080 en HTTP hors Docker |
| `discovery-service` | 8761 | Annuaire des services (Eureka, S61) : chaque service s'y inscrit, la gateway y trouve les services |
| `config-service` | 8888 | Configuration centralisée (Spring Cloud Config, S61) : sert `config-repo/` aux services |
| `auth-service` | 8081 | Authentification, autorisation, gestion des rôles (FR-01 à FR-04) |
| `assujettis-service` | 8082 | Gestion des listes nominatives d'assujettis (FR-05 à FR-08) |
| `declaration-service` | 8083 | Cœur métier : création et soumission des déclarations (FR-09 à FR-16) |
| `document-service` | 8084 | Récépissés PDF et stockage sécurisé de documents (FR-17 à FR-19) |
| `workflow-service` | 8085 | Cycle de contrôle : dossier de suivi par dépôt, examen, observation et réponse sous 60 jours, mise en demeure automatique, transmission au parquet, clôture (FR-20 à FR-26), voir [docs/workflow.md](docs/workflow.md) |
| `reconciliation-service` | 8086 | Rapprochement de chaque dépôt avec la DGI, l'ANCFCC et la NARSA (connecteurs simulés, S31 à S33, FR-27 à FR-30) |
| `notification-service` | 8087 | Notifications et rappels (FR-34 à FR-36) |
| `audit-service` | 8088 | Journalisation immuable et traçabilité (FR-37, FR-38) |
| `reporting-service` | 8089 | Squelette sans fonction métier (FR-39, FR-40 à venir) ; le tableau de bord de conformité (S74) est servi par `assujettis-service` |
| `scoring-service` | 8090 | Score de risque de chaque déclaration, de 0 à 100, et ses facteurs : régression logistique entraînée sur des données synthétiques (Python / FastAPI / scikit-learn, S34 à S36, FR-31 à FR-33), voir [docs/score-risque.md](docs/score-risque.md) |
| `frontend/` | 3000 | Interface web React + Vite (nginx en HTTPS, TLS 1.3, relaie `/api` vers la gateway) |
| `config-repo/` | - | Configuration des services dans docker compose (adresses, routes, réglages), **sans aucun secret** (S61) |
| `infra/` | - | Politiques Conftest, création des bases PostgreSQL, image des certificats de test (`tls-init`) ; le fichier docker compose est à la racine |
| `docs/` | - | Architecture, guide de déploiement, dossier UML, documentation par sujet, ADR ([index](docs/README.md)) |

## Prérequis

- **Pour lancer la plateforme** : Docker avec Compose v2 (8 Go de mémoire pour Docker), Git, Python 3.10 ou plus pour
  les scripts. Tout est compilé dans les images : voir le [guide de déploiement](docs/guide-deploiement.md#0-prérequis).
- **Pour développer** : JDK 21, Maven 3.9+, Node.js 22 (`frontend/`), Python 3.12 (`scoring-service`, scripts).

## Build

```bash
# Tous les services Java : compilation + tests
mvn clean verify

# Un seul service (et ses dépendances internes)
mvn -pl declaration-service -am clean verify

# Sans les tests
mvn clean package -DskipTests
```

## Lancer la plateforme

Pas à pas, avec le résultat attendu de chaque étape, l'exploitation et le dépannage :
[docs/guide-deploiement.md](docs/guide-deploiement.md). En bref :

```bash
python3 scripts/generer-env.py      # .env avec des secrets aléatoires (droits 600, aucune valeur affichée)
docker compose up -d --build --wait --wait-timeout 900
scripts/tls-ca.sh                   # autorité de test -> infra/tls/ca.crt, à importer dans le navigateur (docs/tls.md)
curl --cacert infra/tls/ca.crt https://localhost:8443/actuator/health   # gateway ; interface : https://localhost:3000
```

Si `FRONTEND_PORT` est défini dans `.env`, l'interface écoute sur ce port. Sous Windows (Git Bash), le curl livré avec
le système demande une configuration particulière : voir « Dépannage » dans le guide de déploiement.

Un `.env` existant n'est jamais écrasé : `python3 scripts/generer-env.py --verifier` le contrôle (variables manquantes,
valeurs de DEV, formats) et `--completer` ajoute les variables apparues depuis.

HTTPS uniquement, en TLS 1.3 (S57) : les certificats de test sont générés au premier démarrage, jamais versionnés, et
les services internes sont sur un réseau isolé, sans port publié ni accès à Internet. Pour faire confiance à
l'autorité de test (navigateur, curl, scripts) et pour mettre à jour une installation existante (`docker compose down`
avant le premier démarrage), voir `docs/tls.md`.

Pour une démonstration, `scripts/donnees-synthetiques.py` remplit la plateforme par son API avec des données
inventées (S63) : liste des assujettis validée, comptes (autorité de tutelle, magistrats, déclarants), déclarations
en brouillon ou déposées, dossiers de suivi à différentes étapes. Les comptes créés sont écrits hors du dépôt, voir
`docs/donnees-synthetiques.md`. Avec `--temoins`, six agents témoins ont des écarts connus avec les données simulées
des administrations (S31 à S33, `docs/rapprochement.md`) : le magistrat de CRC_RABAT les examine et les qualifie, et
trie ses dossiers par score de risque (S34 à S36, `docs/score-risque.md`).

```bash
python3 scripts/donnees-synthetiques.py --env-file .env              # 40 agents par défaut ; HTTPS avec infra/tls/ca.crt
python3 scripts/donnees-synthetiques.py --env-file .env --temoins    # + 6 témoins du rapprochement
```

Chaque service a sa propre base PostgreSQL, créée au premier démarrage, et son schéma est versionné par Flyway
(S59, `docs/bases-de-donnees.md`). Pour lancer un seul service hors Docker, il faut lui donner sa base
(`DB_URL`, `DB_USER`, `DB_PASSWORD`) :

```bash
DB_URL=jdbc:postgresql://localhost:5432/auth DB_USER=auth DB_PASSWORD=... mvn -pl auth-service spring-boot:run
curl http://localhost:8081/actuator/health
```

Dans docker compose, chaque service Java lit sa configuration au démarrage dans `config-service` (dossier versionné
`config-repo/`, où les secrets ne sont que des `${VARIABLES}` résolues par le service avec `.env`) et s'inscrit dans
l'annuaire `discovery-service`, où la gateway trouve les services (routes `lb://nom-du-service`). Voir
`docs/configuration-centralisee.md` (S61).

Chaque conteneur a un healthcheck et redémarre seul s'il s'arrête ; un service arrêté ne bloque pas les autres, la
gateway répond 503 pour ses seules routes (S58). `scripts/test-resilience.sh` provoque ces pannes (service, base,
broker, cache) sur la plateforme lancée et vérifie que le reste répond, voir `docs/resilience.md`.

## scoring-service (Python)

Score de risque des déclarations (S34 à S36), voir `docs/score-risque.md`.

```bash
cd scoring-service
python -m venv .venv && source .venv/bin/activate
pip install --require-hashes --only-binary=:all: -r requirements-dev.txt   # verrou (Linux, Python 3.12) : service et tests
pytest
RECONCILIATION_SERVICE_PASSWORD=<16 caractères au moins> uvicorn app.main:app --port 8090
```

## Images Docker

```bash
mvn -pl auth-service -am package -DskipTests
docker build -t dop/auth-service auth-service
```

## Conventions de travail

- Branches : `main` (stable, alimentée uniquement par `develop`), `develop` (intégration), puis `feature/DODP-<n° Jira>-description` (ou `fix/`, `ci/`, `test/`), créées depuis `develop`.
- Commits et titres de PR : préfixés par la clé Jira, ex. `DODP-69 : quality gates` (le lien avec Jira se fait automatiquement).
- Aucun secret dans le dépôt (NF-04) : `.env` et clés sont ignorés par Git.

## Règles de contribution et quality gates (S55)

Tout changement arrive par une pull request : branche de travail vers `develop`, puis `develop` vers `main`. Personne ne pousse directement sur `main` ni sur `develop`, administrateurs compris.

| Règle | `main` | `develop` |
|---|---|---|
| Pull request obligatoire | oui | oui |
| Relecture | **au moins 1 relecture approuvée**, par une autre personne que l'auteur ; un nouveau push retire l'approbation | non exigée |
| Pipeline verte | les 13 vérifications ci-dessous | les 13 vérifications ci-dessous |
| Discussions de relecture résolues | oui | oui |
| Méthode de fusion | commit de fusion (`develop` reste l'ancêtre de `main`) | squash ou commit de fusion |
| Suppression de la branche, force-push | interdits | interdits |
| Contournement | aucun | aucun |

Le relecteur doit avoir l'accès en écriture au dépôt (*Settings > Collaborators*) : GitHub ne compte pas les autres approbations, et l'auteur d'une PR ne peut pas l'approuver. La relecture par le propriétaire désigné dans `CODEOWNERS` n'est pas imposée, pour que `main` ne dépende pas d'une seule personne ; elle s'active avec `require_code_owner_review` dans `.github/rulesets/main.json`.

Ces règles sont des *rulesets* GitHub versionnés dans `.github/rulesets/` (`main.json`, `develop.json`). Pour les appliquer, ou vérifier qu'elles sont en place (GitHub CLI connecté avec les droits administrateur du dépôt) :

```bash
python3 scripts/regles-github.py verifier                 # lecture seule : écarts entre GitHub et les fichiers
python3 scripts/regles-github.py appliquer --simulation   # aperçu, rien n'est envoyé
python3 scripts/regles-github.py appliquer                # crée ou met à jour, puis vérifie
```

Sans Python : `gh api -X POST repos/<propriétaire>/<dépôt>/rulesets --input .github/rulesets/main.json` (de même pour `develop.json`), ou *Settings > Rules > Rulesets > New ruleset > Import a ruleset*.

Vérifications exigées : nom exact du job GitHub Actions (seule l'application GitHub Actions peut fournir ces statuts) et seuil qui le fait échouer.

| Vérification | Workflow | Échoue si |
|---|---|---|
| `Build and test (Java 21)` | `ci.yml` | compilation ou test JUnit en échec, dont la matrice RBAC/ABAC (S54) |
| `Test scoring-service (Python 3.12)` | `ci.yml` | test pytest en échec |
| `Test des scripts (Python 3.12)` | `ci.yml` | test des scripts en échec : données synthétiques, certificats TLS, règles de branche, diagrammes UML périmés ou contraires au code (S75), générateur de `.env`, liens et chemins cassés dans la documentation (S76) |
| `Lint, tests, build, audit (Node 22)` | `frontend.yml` | erreur ou avertissement ESLint, test Vitest, erreur de types, `npm audit` HIGH ou CRITICAL |
| `SonarCloud analysis (Java 21)` | `sonar.yml` | Quality Gate SonarCloud rouge (par défaut « Sonar way », sur le nouveau code : notes A en fiabilité, sécurité et maintenabilité, 100 % des hotspots de sécurité revus, couverture ≥ 80 %, duplication ≤ 3 %) |
| `OWASP Dependency-Check` | `security-sca.yml` | dépendance touchée par une CVE de score CVSS ≥ 9 |
| `Trivy - dependances (filesystem)` | `security-sca.yml` | vulnérabilité CRITICAL corrigée en amont dans une dépendance |
| `Trivy - images de conteneurs` | `security-sca.yml` | vulnérabilité CRITICAL corrigée en amont dans une image |
| `Gitleaks` | `secrets-scan.yml` | secret dans le code ou l'historique |
| `Trivy config (Dockerfile, compose, K8s)` | `iac-scan.yml` | mauvaise configuration HIGH ou CRITICAL |
| `Lint des workflows (actionlint)` | `iac-scan.yml` | erreur dans un workflow |
| `Conftest (Dockerfile + compose)` | `compliance.yml` | règle `deny` des politiques `infra/policies` |
| `Compose up, smoke test, infra check, ZAP` | `dast.yml` | stack qui ne démarre pas, test de fumée, TLS 1.3, résilience, données synthétiques, port ou conteneur root, **ou règle `FAIL` de `.zap/rules.tsv`** : plus de 40 règles passives de ZAP (en-têtes de sécurité, cookies, fuites d'information, contenu mixte, redirections) |

Les seuils s'enchaînent : SonarCloud sur le code, puis SCA sur les dépendances et les images, puis ZAP sur l'application en marche.

Toute exception passe par une PR relue, comme le reste : suppression de CVE datée et justifiée (`.github/dependency-check-suppressions.xml`), règle ZAP passée en `WARN` ou `IGNORE` avec sa raison dans `.zap/rules.tsv`, politique Conftest modifiée. `.github/` et `infra/` ont un propriétaire désigné (`CODEOWNERS`). Un test (`scripts/tests/test_regles_github.py`) vérifie que les vérifications exigées sont exactement les jobs lancés sur les pull requests : un job ajouté ou renommé sans mise à jour des rulesets fait échouer la CI au lieu de bloquer toutes les PR. Les PR de Dependabot visent `develop` ; elles ont besoin de `SONAR_TOKEN` et `NVD_API_KEY` dans les secrets Dependabot.

## État du projet

Les fonctions du cahier des charges sont développées et testées. Restent le déploiement continu (S56), le rapport et
les diapositives, puis les pistes d'industrialisation (Kubernetes, Ansible, supervision, SIEM). Voir
[docs/ETAT-AVANCEMENT.md](docs/ETAT-AVANCEMENT.md) et les [décisions d'architecture](docs/decisions/) (ADR 0001 à 0012).

## Documents

Voir l'[index de `docs/`](docs/README.md) et le cahier des charges du projet, notamment `docs/architecture.md` (architecture technique : services, flux, sécurité, limites, S76), `docs/guide-deploiement.md` (installation pas à pas, exploitation, dépannage, grille de validation, S76), `docs/uml/README.md` (dossier de conception UML : cas d'utilisation, classes, séquences, états, déploiement, S75), `docs/scenario-demo.md` (scénario de démonstration de la soutenance, rejouable sur les données synthétiques, S78), `docs/workflow.md` (cycle de contrôle), `docs/parametres-legaux.md` (délais légaux modifiables), `docs/evenements.md` (RabbitMQ, journal d'audit), `docs/bases-de-donnees.md` (PostgreSQL et migrations Flyway, S59), `docs/resilience.md` (redémarrage indépendant des services et test de pannes, S58), `docs/configuration-centralisee.md` (annuaire Eureka et configuration centralisée sans secret, S61), `docs/rapprochement.md` (rapprochement avec la DGI, l'ANCFCC et la NARSA, écarts et leur qualification, S31 à S33), `docs/score-risque.md` (score de risque des déclarations, fiche du modèle, tri par risque et facteurs, S34 à S36), `docs/tls.md` (HTTPS TLS 1.3, certificats de test, réseau isolé, S57), `docs/donnees-synthetiques.md` (jeu de données de démonstration, S63), `docs/securite.md` et `docs/rbac-abac.md` (matrice des accès et ses tests, S54).
