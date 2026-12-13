# infra

Éléments d'infrastructure utilisés par `docker-compose.yml` (à la racine du dépôt) et par la CI. Les pipelines sont
des workflows GitHub Actions (`.github/workflows/`, voir `docs/ci-cd.md`) ; il n'y a ni manifeste Kubernetes ni
autre outil de CI. Architecture : `docs/architecture.md` ; installation : `docs/guide-deploiement.md`.

| Dossier | Contenu |
|---|---|
| `policies/` | règles OPA / Conftest sur les Dockerfile et `docker-compose.yml` (workflow `compliance.yml`) |
| `postgres/` | création des bases et des comptes PostgreSQL, une base par service (S59) |
| `tls/` | image du service `tls-init` : certificats TLS de test générés au premier démarrage, jamais versionnés (S57, `docs/tls.md`) ; `ca.crt` copié ici par `scripts/tls-ca.sh` est ignoré par git |
