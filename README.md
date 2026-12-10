# DOP Platform - Déclaration Obligatoire du Patrimoine

> **Démonstrateur académique** inspiré de la loi 54-06. Ce n'est pas un système officiel de la Cour des comptes. Données de test synthétiques uniquement.

Projet  DevSecOps - cycle ingénieur, filière Cybersécurité. Architecture microservices Java / Spring Boot (+ un service Python pour le scoring).

## Structure du dépôt

| Dossier | Port | Rôle |
|---|---|---|
| `api-gateway` | 8443 | Point d'entrée unique (HTTPS, TLS 1.3), routage, rate limiting ; 8080 en HTTP hors Docker |
| `auth-service` | 8081 | Authentification, autorisation, gestion des rôles (FR-01 à FR-04) |
| `assujettis-service` | 8082 | Gestion des listes nominatives d'assujettis (FR-05 à FR-08) |
| `declaration-service` | 8083 | Cœur métier : création et soumission des déclarations (FR-09 à FR-16) |
| `document-service` | 8084 | Récépissés PDF et stockage sécurisé de documents (FR-17 à FR-19) |
| `workflow-service` | 8085 | Cycle de contrôle : dossier de suivi par dépôt, examen, observation et réponse sous 60 jours, mise en demeure automatique, transmission au parquet, clôture (FR-20 à FR-26), voir [docs/workflow.md](docs/workflow.md) |
| `reconciliation-service` | 8086 | Recoupement avec administrations externes simulées (FR-27 à FR-30) |
| `notification-service` | 8087 | Notifications et rappels (FR-34 à FR-36) |
| `audit-service` | 8088 | Journalisation immuable et traçabilité (FR-37, FR-38) |
| `reporting-service` | 8089 | Statistiques et tableaux de bord (FR-39, FR-40) |
| `scoring-service` | 8090 | Score de risque par IA (Python / FastAPI, FR-31 à FR-33) |
| `frontend/` | 3000 | Interface web React + Vite (nginx en HTTPS, TLS 1.3, relaie `/api` vers la gateway) |
| `infra/` | - | Docker Compose / Kubernetes, CI/CD, outils de sécurité |
| `docs/` | - | Conception, documentation, ADR |

## Prérequis

- JDK 21
- Maven 3.9+
- Python 3.12+ (uniquement pour `scoring-service`)
- Docker (pour les images)
- Git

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

```bash
cp .env.example .env      # puis remplacer chaque valeur de DEV (voir les commentaires du fichier)
docker compose up -d --build
scripts/tls-ca.sh         # autorité de test -> infra/tls/ca.crt, à importer dans le navigateur (docs/tls.md)
curl --cacert infra/tls/ca.crt https://localhost:8443/actuator/health   # gateway ; interface : https://localhost:3000
```

HTTPS uniquement, en TLS 1.3 (S57) : les certificats de test sont générés au premier démarrage, jamais versionnés, et
les services internes sont sur un réseau isolé, sans port publié ni accès à Internet. Pour faire confiance à
l'autorité de test (navigateur, curl, scripts) et pour mettre à jour une installation existante (`docker compose down`
avant le premier démarrage), voir `docs/tls.md`.

Pour une démonstration, `scripts/donnees-synthetiques.py` remplit la plateforme par son API avec des données
inventées (S63) : liste des assujettis validée, comptes (autorité de tutelle, magistrats, déclarants), déclarations
en brouillon ou déposées, dossiers de suivi à différentes étapes. Les comptes créés sont écrits hors du dépôt, voir
`docs/donnees-synthetiques.md`.

```bash
python3 scripts/donnees-synthetiques.py --env-file .env    # 40 agents par défaut ; HTTPS avec infra/tls/ca.crt
```

Chaque service a sa propre base PostgreSQL, créée au premier démarrage, et son schéma est versionné par Flyway
(S59, `docs/bases-de-donnees.md`). Pour lancer un seul service hors Docker, il faut lui donner sa base
(`DB_URL`, `DB_USER`, `DB_PASSWORD`) :

```bash
DB_URL=jdbc:postgresql://localhost:5432/auth DB_USER=auth DB_PASSWORD=... mvn -pl auth-service spring-boot:run
curl http://localhost:8081/actuator/health
```

Chaque conteneur a un healthcheck et redémarre seul s'il s'arrête ; un service arrêté ne bloque pas les autres, la
gateway répond 503 pour ses seules routes (S58). `scripts/test-resilience.sh` provoque ces pannes (service, base,
broker, cache) sur la plateforme lancée et vérifie que le reste répond, voir `docs/resilience.md`.

## scoring-service (Python)

```bash
cd scoring-service
python -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
pytest
uvicorn app.main:app --port 8090
```

## Images Docker

```bash
mvn -pl auth-service -am package -DskipTests
docker build -t dop/auth-service auth-service
```

## Conventions de travail

- Branches : `main` (stable), `develop`, puis `feature/DOP-<n°ticket Jira>-description`.
- Commits : préfixer par la clé Jira, ex. `DOP-12 ajoute le module auth-service` (le lien avec Jira se fait automatiquement).
- Aucun secret dans le dépôt (NF-04) : `.env` et clés sont ignorés par Git.

## Documents

Voir `docs/` et le cahier des charges du projet, notamment `docs/workflow.md` (cycle de contrôle), `docs/parametres-legaux.md` (délais légaux modifiables), `docs/evenements.md` (RabbitMQ, journal d'audit), `docs/bases-de-donnees.md` (PostgreSQL et migrations Flyway, S59), `docs/resilience.md` (redémarrage indépendant des services et test de pannes, S58), `docs/tls.md` (HTTPS TLS 1.3, certificats de test, réseau isolé, S57), `docs/donnees-synthetiques.md` (jeu de données de démonstration, S63), `docs/securite.md` et `docs/rbac-abac.md` (matrice des accès et ses tests, S54).
