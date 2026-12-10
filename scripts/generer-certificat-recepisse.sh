#!/usr/bin/env bash
# S24 - Genere le certificat qui signe les recepisses PDF (auto-signe, RSA 3072, 2 ans) et l'ecrit dans .env
# (RECEPISSE_KEYSTORE_BASE64 + RECEPISSE_KEYSTORE_PASSWORD). Rien n'est affiche ni versionne : .env est ignore par git.
# Sans ce script, document-service genere un certificat ephemere a chaque demarrage (demonstrateur).
# Usage : scripts/generer-certificat-recepisse.sh [chemin du .env]   (defaut : .env a la racine du depot)
set -euo pipefail

ENV_FILE="${1:-$(cd "$(dirname "$0")/.." && pwd)/.env}"
[ -f "$ENV_FILE" ] || { echo "Fichier $ENV_FILE introuvable : cp .env.example .env d'abord" >&2; exit 1; }
command -v openssl >/dev/null || { echo "openssl est requis" >&2; exit 1; }

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
umask 077

openssl req -x509 -newkey rsa:3072 -sha256 -days 730 -nodes \
  -subj "/C=MA/O=Demonstrateur academique DOP/OU=document-service/CN=DOP - signature des recepisses" \
  -addext "basicConstraints=critical,CA:FALSE" \
  -addext "keyUsage=critical,digitalSignature,nonRepudiation" \
  -keyout "$TMP/cle.pem" -out "$TMP/certificat.pem" 2>/dev/null

RECEPISSE_KEYSTORE_PASSWORD="$(openssl rand -hex 24)"
export RECEPISSE_KEYSTORE_PASSWORD                 # passe a openssl par l'environnement, pas en argument
openssl pkcs12 -export -name recepisses -inkey "$TMP/cle.pem" -in "$TMP/certificat.pem" \
  -passout env:RECEPISSE_KEYSTORE_PASSWORD -out "$TMP/recepisses.p12"
KEYSTORE_B64="$(openssl base64 -A -in "$TMP/recepisses.p12")"

# Remplace les anciennes valeurs eventuelles, sans toucher au reste du fichier.
grep -v -e '^RECEPISSE_KEYSTORE_BASE64=' -e '^RECEPISSE_KEYSTORE_PASSWORD=' "$ENV_FILE" > "$TMP/env" || true
{
  cat "$TMP/env"
  echo "RECEPISSE_KEYSTORE_BASE64=$KEYSTORE_B64"
  echo "RECEPISSE_KEYSTORE_PASSWORD=$RECEPISSE_KEYSTORE_PASSWORD"
} > "$ENV_FILE"

echo "Certificat de signature des recepisses ecrit dans $ENV_FILE"
openssl x509 -in "$TMP/certificat.pem" -noout -subject -enddate -fingerprint -sha256
echo "Redemarrer document-service : docker compose up -d document-service"
