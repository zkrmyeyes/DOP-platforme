# infra

Docker Compose / manifests Kubernetes, config CI/CD (Jenkins ou GitLab CI), scripts SonarQube / ZAP / Trivy. Rempli dans les sprints suivants.

| Dossier | Contenu |
|---|---|
| `policies/` | règles OPA / Conftest sur les Dockerfile et `docker-compose.yml` (workflow `compliance.yml`) |
| `postgres/` | création des bases et des comptes PostgreSQL, une base par service (S59) |
| `tls/` | image du service `tls-init` : certificats TLS de test générés au premier démarrage, jamais versionnés (S57, `docs/tls.md`) ; `ca.crt` copié ici par `scripts/tls-ca.sh` est ignoré par git |
