#!/bin/sh
# S57 (NF-01) - Copie l'autorite de test de la plateforme demarree (certificat ca.crt du volume dop-tls) pour la donner
# aux clients : navigateur (voir docs/tls.md), curl --cacert, scripts de test (DOP_CA).
# Usage : scripts/tls-ca.sh [destination]      (defaut : infra/tls/ca.crt, ignore par git)
# Sans shell POSIX (PowerShell) : docker cp dop-gateway:/tls/ca.crt infra/tls/ca.crt
set -eu
DEST="${1:-$(dirname "$0")/../infra/tls/ca.crt}"
mkdir -p "$(dirname "$DEST")"
if ! docker cp dop-gateway:/tls/ca.crt "$DEST.nouveau" >/dev/null 2>&1; then
  rm -f "$DEST.nouveau"
  echo "tls-ca : autorite introuvable ; la plateforme est-elle demarree (docker compose up -d) ?" >&2
  exit 1
fi
mv -f "$DEST.nouveau" "$DEST"
echo "Autorite de test copiee dans $DEST"
if command -v openssl >/dev/null 2>&1; then
  openssl x509 -noout -subject -enddate -fingerprint -sha256 -in "$DEST"
fi
