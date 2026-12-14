# Pipeline CI/CD DevSecOps - DOP Platform

Pipeline aligné sur le schéma OWASP DevSecOps : chaque étape est un workflow GitHub Actions, bloquant au-delà d'un seuil défini.

| # | Étape OWASP | Workflow | Outil | Seuil bloquant | Exigence |
|---|---|---|---|---|---|
| 1 | Git | rulesets `.github/rulesets/` (`scripts/regles-github.py`), `CODEOWNERS`, PR template | GitHub | PR + 13 vérifications requises sur `main` et `develop`, 1 relecture sur `main` | S2, S55 |
| 2 | Secret scanning | `secrets-scan.yml` | gitleaks 8.21 | tout secret, fichier `.env`/`.pem` versionné | NF-04 |
| 3 | SCA | `security-sca.yml` | OWASP Dependency-Check, Trivy fs, Dependabot | CVSS ≥ 9 | NF-06 |
| 4 | SAST | `sonar.yml` + `ci.yml` | SonarCloud + JaCoCo | Quality Gate rouge | NF-07 |
| 5 | IaC scanning | `iac-scan.yml` | Trivy config, actionlint | HIGH/CRITICAL | NF-06 |
| 6 | Container scanning | `security-sca.yml` (job images) | Trivy image | CRITICAL | NF-06 |
| 7 | DAST | `dast.yml` | OWASP ZAP baseline | règles `FAIL` de `.zap/rules.tsv` (job en échec : `fail_action`) | NF-07, S55 |
| 8 | Infra scanning | `dast.yml` | contrôle des ports, utilisateurs, Docker Bench | port non autorisé, conteneur root | NF-03 |
| - | Chiffrement en transit | `dast.yml` (étape « TLS 1.3 ») + `TlsTests` (gateway) | openssl, curl, JUnit | TLS 1.2 ou HTTP en clair accepté, certificat non vérifié, réseau des services non isolé | NF-01, S57 |
| 9 | Compliance / PaC | `compliance.yml` | OPA Conftest (`infra/policies/*.rego`) | toute règle `deny` | NF-01/03/04/10 |
| - | Test d'intégration | `dast.yml` (`scripts/smoke-test.sh`, en HTTPS) | curl | routage, JWT, 401, 429, rapprochement et score de risque du dépôt de test, tri des dossiers par risque, chemins `/interne` fermés | S4, S31, S34, S35 |
| - | Données synthétiques | `ci.yml` (job scripts) + `dast.yml` (`scripts/donnees-synthetiques.py --temoins`, en HTTPS) | unittest, chargement par l'API puis relance | test en échec, erreur d'API, doublon à la relance, nombre d'écarts d'un témoin du rapprochement, score de risque absent ou mal ordonné, lettre morte | S63, S31, S34 |
| - | Modèle de score de risque | `ci.yml` (job « Test scoring-service ») | pytest (verrou `scoring-service/requirements-dev.txt` avec empreintes SHA-256, roues binaires seulement) | test en échec : AUC sous 0,8, indicateur qui ne relève pas le risque, ordre des témoins, compte de service, champ nominatif accepté | S34, S36 |
| - | Dossier de conception UML | `ci.yml` (job scripts, `scripts/tests/test_uml.py`) | `scripts/uml.py verifier` | image SVG absente ou générée depuis un autre source ; acteur, classe, attribut, méthode, valeur d'énumération ou appel HTTP d'un diagramme absent du code | S75 |
| - | Environnement et documentation | `dast.yml` (`scripts/generer-env.py` puis `--verifier`) + `ci.yml` (job scripts, `test_generer_env.py`, `test_documentation.py`) | unittest | variable de `.env.example` inconnue du générateur, valeur de DEV, format de clé ou de mot de passe invalide, valeur affichée ; lien ou chemin cassé dans un document, service de `docker-compose.yml` absent de l'architecture | S76 |
| - | Scénario de démonstration | `ci.yml` (job scripts, `scripts/tests/test_scenario_demo.py`) | unittest | libellé d'interface cité absent de `frontend/src/i18n/fr.ts`, compte ou témoin absent de `scripts/donnees-synthetiques.py`, script absent, déroulé qui ne tient plus en 12 minutes | S78 |
| - | Qualité du front | `frontend.yml` | ESLint (TypeScript, hooks React, accessibilité JSX), Vitest + Testing Library, `tsc`, `npm audit` | erreur ou avertissement ESLint, test en échec, erreur de types, vulnérabilité HIGH/CRITICAL | S84 |

## Déclenchement

- `main` et `develop` : tous les workflows à chaque push (et chaque semaine pour SCA et DAST, nouvelles CVE).
- Branches de travail (`feature/**`, `fix/**`) : la CI complète tourne **une fois par commit**, via la pull request vers `develop`. Seul le scan de secrets (`secrets-scan.yml`) tourne aussi à chaque push, avant même l'ouverture de la PR. Les deux lancements par commit doublaient les téléchargements Maven Central, d'où des échecs HTTP 429.
- Cache Maven (`ci.yml`, `sonar.yml`, `security-sca.yml`) : clé = empreinte des `pom.xml`, avec **restauration partielle** (`restore-keys`). Quand une PR modifie un `pom.xml`, le job repart du cache le plus récent et ne télécharge que les nouvelles dépendances, au lieu de tout retélécharger (cause principale des HTTP 429 restants). Les nouvelles tentatives de `.mvn/maven.config` (6 essais, 15 s) restent en place.
- Maven réessaie 6 fois, toutes les 15 s, un téléchargement refusé (`.mvn/maven.config`).
- Le front (`frontend.yml`) tourne sur toutes les pull requests vers `main` et `develop`, sans filtre de chemins : sa vérification est exigée (S55), elle doit donc toujours rendre un statut.

## Tests locaux

```bash
# Politiques (Conftest)
conftest test --policy infra/policies --namespace dockerfile --parser dockerfile $(git ls-files '*Dockerfile')
conftest test --policy infra/policies --namespace compose docker-compose.yml

# Stack complète + test de fumée (HTTPS : le script copie l'autorité de test de la stack, voir docs/tls.md)
# Étapes détaillées, administrateur et données de démonstration : docs/guide-deploiement.md
python3 scripts/generer-env.py && docker compose up -d --build --wait
./scripts/smoke-test.sh https://localhost:8443
```

## Secrets GitHub requis (Settings > Secrets and variables > Actions)

| Secret | Usage |
|---|---|
| `SONAR_TOKEN` | analyse SonarCloud |
| `NVD_API_KEY` | mise à jour de la base NVD (Dependency-Check) |

## Protection des branches (S55)

Règles, liste exacte des 13 vérifications exigées et seuils : README, section « Règles de contribution et quality gates ». Elles sont versionnées en *rulesets* (`.github/rulesets/main.json`, `develop.json`) et appliquées ou vérifiées par `python3 scripts/regles-github.py appliquer|verifier`. Les vérifications exigées ne demandent pas une branche à jour de sa base : sur une pull request, les workflows tournent déjà sur le commit de fusion (`refs/pull/<n>/merge`), et `main` ne reçoit que `develop`.

## En cas d'échec

| Job rouge | Cause probable | Action |
|---|---|---|
| gitleaks | secret commité | le révoquer, le retirer de l'historique, le déplacer dans les secrets |
| Dependency-Check / Trivy | CVE critique | monter la dépendance ; sinon suppression datée dans `.github/dependency-check-suppressions.xml` |
| Sonar | Quality Gate | corriger les issues ou la couverture sur le nouveau code |
| Conftest | règle `deny` | corriger le Dockerfile / compose selon le message (NF cité) |
| dast | healthcheck, port, 401/429 | `compose.log` dans l'artefact `dast-infra-reports` |
| dast, étape ZAP | règle `FAIL` de `.zap/rules.tsv` déclenchée | règle et URL dans le journal de l'étape (`FAIL-NEW`) et l'artefact `zap-baseline-report` ; corriger la réponse de la gateway ; un faux positif passe en `WARN` avec sa raison, par une PR relue |
| scripts, règles de branche | job ajouté ou renommé sans mise à jour des rulesets | ajouter ou renommer la vérification dans `.github/rulesets/*.json` et le README, puis `python3 scripts/regles-github.py appliquer` après la fusion |
| scripts / données synthétiques | test du générateur ou des certificats TLS, ou API qui refuse une étape du chargement | `python3 -m unittest discover -s scripts/tests -v` ; le message `ERREUR - <méthode> <chemin> : HTTP <code>` de l'étape DAST nomme l'appel refusé (`docs/donnees-synthetiques.md`) |
| dast, étape « Préparer l'environnement » | variable ajoutée à `.env.example` sans être déclarée dans `scripts/generer-env.py` | la déclarer (générée ou reprise), voir `docs/secrets-management.md` (« Ajouter un nouveau secret ») |
| scripts, documentation | lien ou chemin cassé, service absent de `docs/architecture.md` | corriger le document cité dans le message du test |
| dast, étape TLS 1.3 | protocole, certificat ou réseau | message de l'étape ; `docs/tls.md` |
| frontend | ESLint, test, types, `npm audit` | `npm run lint`, `npm test`, `npm run build` ou `npm audit` dans `frontend/` ; une vulnérabilité se corrige par `npm audit fix` ou la montée de la dépendance |

## Limites connues / suite

- ZAP tourne en baseline (passif) non authentifié ; l'étape suivante est un scan actif authentifié avec l'OpenAPI.
- Pas de publication d'images (GHCR) ni de déploiement : à ajouter sur `main` après validation.
