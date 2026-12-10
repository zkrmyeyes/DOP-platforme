#!/bin/sh
# S59 / DODP-73 - Une base et un compte par service, créés au PREMIER démarrage du volume postgres-data
# (script lancé par l'image officielle depuis /docker-entrypoint-initdb.d).
#
# - Chaque service se connecte avec son propre compte, propriétaire de sa seule base : il n'a aucun droit sur
#   les bases des autres services (CONNECT retiré à PUBLIC).
# - Les tables ne sont PAS créées ici : chaque service applique ses migrations Flyway au démarrage.
# - Mots de passe lus dans l'environnement du conteneur (fichier .env), jamais dans le dépôt.
#
# Pour repartir de zéro (toutes les données perdues) : docker compose down -v
set -eu

creer_base() {
  service="$1"
  mot_de_passe="$2"
  if [ -z "$mot_de_passe" ]; then
    echo "S59 : mot de passe de la base '$service' manquant (voir .env.example)" >&2
    exit 1
  fi
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
       -v service="$service" -v mot_de_passe="$mot_de_passe" <<'SQL'
CREATE ROLE :"service" LOGIN PASSWORD :'mot_de_passe';
CREATE DATABASE :"service" OWNER :"service" ENCODING 'UTF8';
REVOKE ALL ON DATABASE :"service" FROM PUBLIC;
SQL
  echo "S59 : base '$service' et son compte créés"
}

creer_base auth "${AUTH_DB_PASSWORD:-}"
creer_base assujettis "${ASSUJETTIS_DB_PASSWORD:-}"
creer_base declaration "${DECLARATION_DB_PASSWORD:-}"
creer_base document "${DOCUMENT_DB_PASSWORD:-}"
creer_base workflow "${WORKFLOW_DB_PASSWORD:-}"
creer_base notification "${NOTIFICATION_DB_PASSWORD:-}"
creer_base audit "${AUDIT_DB_PASSWORD:-}"
