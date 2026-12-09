# DOP-Platform : contexte pour Claude Code

Lis ce fichier en entier, puis `docs/CONTEXTE-PROJET.md`, `docs/TACHES-EN-COURS.md` et `docs/securite.md`
avant toute modification. L'export Jira (si present) est dans `docs/jira/`.

## Le projet
- **DOP-Platform** = « Declaration Obligatoire du Patrimoine » : demonstrateur academique **DevSecOps** (ENSA),
  inspire de la loi marocaine 54-06. Donnees **synthetiques uniquement**, application non exposee a Internet.
- Architecture microservices : Java 21, Spring Boot 3.5.16, Spring Cloud 2025.0.3, frontend React (Vite) servi par
  nginx-unprivileged, scoring Python (FastAPI), Redis, Docker Compose.
- Package Java racine : `ma.ensa.dop.<service>`.

| Service | Port interne | Remarque |
|---|---|---|
| api-gateway | 8080 (publie) | seul service expose, valide le JWT |
| auth-service | 8081 | inscription, login, JWT, roles, MFA (TOTP) |
| assujettis-service | 8082 | import CSV, verification, echeances |
| declaration-service | 8083 | brouillons, biens immobiliers (S14, S15 faits) |
| document-service | 8084 | squelette |
| workflow-service | 8085 | squelette |
| reconciliation-service | 8086 | squelette |
| notification-service | 8087 | squelette |
| audit-service | 8088 | journal d'audit immuable chaine par hash (fait) |
| reporting-service | 8089 | squelette |
| scoring-service (Python) | 8090 | endpoint de sante + 1 test |
| frontend | 8080 dans le conteneur, **4000** sur l'hote | voir pieges Windows |

## L'utilisateur et la facon de repondre
- Etudiant francophone en cybersecurite, a l'aise mais pas expert Git/DevOps. **Reponds en francais, simplement.**
- Explique le *pourquoi* de chaque commande (c'est un projet d'apprentissage DevSecOps). Une etape a la fois.
- Demande confirmation avant toute operation destructive ou irreversible (reset, force-push, suppression de branche,
  `git clean`, suppression de fichiers).
- Environnement : **Windows 11, Git Bash**, Docker Desktop. Dossier local : `~/Downloads/DOP-Platform`.

## Depots et Git
- Depot de travail : `github.com/zkrmyeyes/DOP-platforme` (**prive**, appartient a l'utilisateur). Remote `origin`.
- Le depot public de l'equipe (`yasser-ch/DOP-Platform`) n'est qu'une **reference** : ne jamais y pousser.
- Branches : `main` (stable), `develop` (integration, branche de depart), `feature/DODP-<cle Jira>-<description>`.
  Une branche par story, PR vers `develop`, **Squash and merge**, CI verte obligatoire (pas de protection de branche
  active sur le plan gratuit : respecter la regle a la main).
- Titre de PR et commits commencent par la cle Jira : `DODP-27: saisie des revenus`.
- **Ne jamais committer** : `.env`, `reports/`, `target/`, `dependency-tree*.txt`, `dependency-trees*.txt`, secrets.
  Ne jamais faire `git add .` sans avoir verifie `git status`.
- `.gitattributes` force LF (scripts shell, Dockerfile, yml, java...) : ne pas le supprimer.

## Commandes utiles
```bash
cp .env.example .env                       # une seule fois (le .env n'est pas versionne)
docker compose build                       # premier build : 3-4 min (cache Maven partage)
docker compose up -d && docker compose ps  # attendre que tout soit "healthy"
FRONTEND_URL=http://localhost:4000 ./scripts/smoke-test.sh
docker compose logs --tail=40 <service>
```
Maven n'est pas forcement installe sur l'hote : utiliser Docker si besoin
`MSYS_NO_PATHCONV=1 docker run --rm -v "$PWD":/w -w /w maven:3.9-eclipse-temurin-21 mvn -B -ntp -pl <module> -am verify`.
Trivy n'est pas installe : `MSYS_NO_PATHCONV=1 docker run --rm -v /var/run/docker.sock:/var/run/docker.sock aquasec/trivy:0.71.0 image --severity CRITICAL --ignore-unfixed <image>`.

## Pieges Windows deja rencontres (ne pas les redecouvrir)
- Windows **reserve les ports 2921 a 3322** : le front est publie sur `FRONTEND_PORT=4000` (dans `.env`). Ne pas utiliser 3000 ni 3100.
- Git Bash reecrit les chemins `/etc/...` : prefixer par `MSYS_NO_PATHCONV=1` ou doubler le slash (`//etc/...`).
- `git config core.filemode false` est positionne localement (faux changements de permissions sur `scripts/smoke-test.sh`,
  qui doit rester `100755` dans Git).
- Pager Git : sortir avec `q`, ou `git config --global core.pager cat`.
- Un build Docker peut echouer sur un telechargement Maven coupe (reseau/VPN) : relancer `docker compose build`.
- `docker compose` exige `.env` (JWT_SECRET, MFA_ENCRYPTION_KEY, DB_PASSWORD, etc.) : sinon tout echoue avec des codes `000`.

## Conventions du code (declaration-service, a verifier dans le code avant d'ajouter)
- Packages `entity`, `repository`, `service`, `controller`, `dto`, `exception`.
- Entites avec constructeurs, `Long` en `GenerationType.IDENTITY`. Base **H2 en memoire**, `ddl-auto: create-drop`
  (**pas de Flyway/Liquibase** : pas de migration SQL a ecrire).
- Services `@Transactional`, exceptions metier + `ApiExceptionHandler` (400/403/404/409).
- `Declaration` porte deja l'annee de reference et un statut ; une declaration soumise est **verrouillee** (409).
- Tests existants a imiter : `BienImmobilierFlowTests`.
- L'identite de l'agent vient du JWT valide par la gateway ; un agent ne voit que ses propres declarations (403 sinon).

## CI/CD (8 workflows dans `.github/workflows/`)
ci, frontend, sonar (SonarCloud), security-sca (OWASP Dependency-Check + Trivy), secrets-scan, iac-scan,
dast (Docker + smoke test + ZAP), compliance (OPA). Secrets GitHub (a mettre dans **Actions ET Dependabot**) :
`SONAR_TOKEN`, `NVD_API_KEY`. SonarCloud : organisation `zkrmyeyes`, cle `zkrmyeyes_DOP-Platform`, Automatic Analysis desactive.
Details et decisions de securite : `docs/securite.md`.

## Regles de securite pour toi
- Jamais de secret, token ou mot de passe dans le code, les logs, les commits ou tes reponses.
- Les vulnerabilites sans correctif disponible ne se « cachent » pas : exception **ecrite, justifiee, avec date de fin**
  (`.trivyignore` avec `exp:` et `.github/dependency-check-suppressions.xml` avec `until`).
- Ne pas passer Spring Boot en 4.x ni accepter les PR Dependabot majeures sans decision explicite de l'utilisateur.
- Avant de declarer une tache terminee : tests verts, build Docker OK, smoke test OK, `git status` propre des fichiers interdits.
