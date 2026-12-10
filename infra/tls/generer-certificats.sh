#!/bin/sh
# S57 (NF-01) - Certificats TLS de test, generes au premier demarrage dans le volume dop-tls (jamais versionnes) :
#   ca.crt        autorite de test, a donner aux clients (navigateur, curl, scripts) ; sa cle est detruite apres usage
#   gateway.*     certificat de l'API Gateway (api-gateway, localhost, 127.0.0.1, ::1)
#   frontend.*    certificat du frontend nginx (frontend, localhost, 127.0.0.1, ::1)
# Cles EC P-256. L'autorite est limitee a ces noms (nameConstraints) : meme importee dans un navigateur, elle ne peut
# garantir aucun autre site. Les certificats existants sont gardes tant qu'ils sont valables plus de 30 jours ; sinon
# tout est regenere (nouvelle autorite : redonner ca.crt aux clients). Usage : generer-certificats.sh [dossier]
set -eu
D="${1:-/tls}"
JOURS_AUTORITE=825
JOURS_SERVEUR=397          # duree maximale acceptee par les navigateurs pour un certificat de serveur
MARGE=$((30 * 24 * 3600))  # regeneration 30 jours avant l'expiration

valable() { [ -s "$D/$1.crt" ] && [ -s "$D/$1.key" ] && openssl x509 -checkend "$MARGE" -noout -in "$D/$1.crt" >/dev/null 2>&1; }
if [ -s "$D/ca.crt" ] && openssl x509 -checkend "$MARGE" -noout -in "$D/ca.crt" >/dev/null 2>&1 \
   && valable gateway && valable frontend; then
  echo "tls-init : certificats valables, rien a faire ($(openssl x509 -noout -enddate -in "$D/gateway.crt"))"
  exit 0
fi

umask 077
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
ec() { openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 -out "$1"; }

ec "$TMP/ca.key"
openssl req -x509 -new -key "$TMP/ca.key" -sha256 -days "$JOURS_AUTORITE" -out "$TMP/ca.crt" \
  -subj "/O=DOP demonstrateur academique/CN=DOP - autorite de test locale" \
  -addext "basicConstraints=critical,CA:TRUE,pathlen:0" \
  -addext "keyUsage=critical,keyCertSign,cRLSign" \
  -addext "nameConstraints=critical,permitted;DNS:localhost,permitted;DNS:api-gateway,permitted;DNS:frontend,permitted;IP:127.0.0.1/255.255.255.255,permitted;IP:0:0:0:0:0:0:0:1/FFFF:FFFF:FFFF:FFFF:FFFF:FFFF:FFFF:FFFF"

for nom in gateway frontend; do
  hote=$([ "$nom" = gateway ] && echo api-gateway || echo frontend)
  ec "$TMP/$nom.key"
  openssl req -new -key "$TMP/$nom.key" -subj "/O=DOP demonstrateur academique/CN=$hote" -out "$TMP/$nom.csr"
  printf '%s\n' "basicConstraints=critical,CA:FALSE" "keyUsage=critical,digitalSignature" "extendedKeyUsage=serverAuth" \
    "subjectAltName=DNS:$hote,DNS:localhost,IP:127.0.0.1,IP:0:0:0:0:0:0:0:1" > "$TMP/$nom.ext"
  openssl x509 -req -in "$TMP/$nom.csr" -CA "$TMP/ca.crt" -CAkey "$TMP/ca.key" -set_serial "0x$(openssl rand -hex 16)" \
    -days "$JOURS_SERVEUR" -sha256 -extfile "$TMP/$nom.ext" -out "$TMP/$nom.crt" 2>/dev/null
  openssl verify -CAfile "$TMP/ca.crt" "$TMP/$nom.crt" >/dev/null
done

# Droits : certificats lisibles par tous ; cle de la gateway pour son seul utilisateur (10001) ; cle du frontend aussi
# pour le groupe 10001, que le conteneur nginx (utilisateur 101) recoit par group_add. La cle de l'autorite n'est pas
# gardee : personne ne pourra signer d'autre certificat avec elle.
chmod 644 "$TMP/ca.crt" "$TMP/gateway.crt" "$TMP/frontend.crt"
chmod 600 "$TMP/gateway.key"
chmod 640 "$TMP/frontend.key"
for f in ca.crt gateway.key gateway.crt frontend.key frontend.crt; do
  cp -p "$TMP/$f" "$D/$f.nouveau" && mv -f "$D/$f.nouveau" "$D/$f"
done
echo "tls-init : nouveaux certificats ; empreinte SHA-256 de l'autorite :"
openssl x509 -noout -fingerprint -sha256 -in "$D/ca.crt"
