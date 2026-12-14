# État d'avancement

Mis à jour le 14 décembre 2026. Le détail par ticket se suit dans Jira et dans les pull requests.

## Terminé

Toutes les fonctions du cahier des charges sont développées, testées et fusionnées dans `develop` :

- comptes, authentification avec double authentification, rôles et accès par ressort (matrice testée) ;
- listes d'assujettis, déclarations de patrimoine, pièces justificatives, récépissé PDF signé ;
- cycle de contrôle : dossier, examen, observation, réponse, mise en demeure, transmission au parquet, clôture ;
- rapprochement avec la DGI, l'ANCFCC et la NARSA, score de risque explicable, journal d'audit chaîné ;
- notifications, tableau de bord, paramètres légaux, données synthétiques et scénario de démonstration ;
- chaîne DevSecOps : 13 vérifications bloquantes (tests, SonarCloud, Dependency-Check, Trivy, Gitleaks, Conftest,
  DAST avec ZAP), TLS 1.3, réseau isolé, secrets hors du dépôt ;
- documentation : architecture, déploiement, UML, un document par sujet, ADR 0001 à 0012.

## Reste à faire

- **Déploiement continu (S56)** : en attente du choix d'un hébergement.
- **Rapport (S77) et diapositives (S78)** : à finaliser avec les exigences de l'encadrant.
- **Validation humaine du guide de déploiement** : grille de la section 10 de [guide-deploiement.md](guide-deploiement.md).
- **Pull request `develop` vers `main`**, relue par une autre personne.
- **Règles de branche** : appliquées par `scripts/regles-github.py` (dépôt public ou GitHub Pro requis).

## Perspectives

Kubernetes, Ansible, supervision (Prometheus et Grafana) et SIEM : voir
[ADR-0012](decisions/0012-exploitation-docker-compose-et-perspectives.md) et la section « Limites connues et
pistes » de [architecture.md](architecture.md#8-limites-connues-et-pistes).

## Où trouver quoi

- Pipelines : `.github/workflows/`
- Tests : `*/src/test/java/` dans chaque service, `frontend/src/**/*.test.*`, `scoring-service/tests`, `scripts/tests`
- Lancement : [guide-deploiement.md](guide-deploiement.md) ; démonstration : [scenario-demo.md](scenario-demo.md)
