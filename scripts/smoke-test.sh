#!/usr/bin/env bash
# Test de fumee de la stack docker compose, via la gateway (seul point d'entree).
# Usage : scripts/smoke-test.sh [http://localhost:8080]
set -uo pipefail
BASE="${1:-http://localhost:8080}"
fail=0
ok()  { echo "OK   - $1"; }
ko()  { echo "FAIL - $1"; fail=1; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

# 1. La gateway route vers les services (sante via StripPrefix)
c=$(code "$BASE/assujettis/actuator/health"); [ "$c" = 200 ] && ok "gateway -> assujettis-service (health 200)" || ko "gateway -> assujettis health ($c)"

# 1b. Frontend (nginx) : page servie et proxy /api -> gateway (meme origine, sans CORS)
FRONT="${FRONTEND_URL:-http://localhost:3000}"
c=$(code "$FRONT/"); [ "$c" = 200 ] && ok "frontend sert la page d'accueil (200)" || ko "frontend / ($c)"
c=$(code "$FRONT/api/assujettis/actuator/health"); [ "$c" = 200 ] && ok "frontend /api -> gateway -> assujettis (200)" || ko "proxy /api ($c)"
c=$(code "$FRONT/une-route-spa"); [ "$c" = 200 ] && ok "routage SPA (index.html en repli)" || ko "repli SPA ($c)"

# 2. Inscription + connexion (auth-service)
EMAIL="smoke-$(date +%s)@example.com"; PASS="Smoke-Test-123!"
c=$(code -X POST "$BASE/auth/register" -H 'Content-Type: application/json' -d "{\"email\":\"$EMAIL\",\"password\":\"$PASS\"}")
[ "$c" = 200 ] || [ "$c" = 201 ] && ok "register ($c)" || ko "register ($c)"
TOKEN=$(curl -s -X POST "$BASE/auth/login" -H 'Content-Type: application/json' \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PASS\"}" | python3 -c 'import sys,json; print(json.load(sys.stdin).get("accessToken",""))' 2>/dev/null)
[ -n "$TOKEN" ] && ok "login : JWT recu" || ko "login : pas de JWT"

# 3. Securite : sans jeton 401, avec jeton accepte (declaration-service valide le JWT d'auth-service)
c=$(code "$BASE/declarations"); [ "$c" = 401 ] && ok "GET /declarations sans jeton -> 401" || ko "sans jeton attendu 401, recu $c"
c=$(code "$BASE/declarations" -H "Authorization: Bearer $TOKEN"); [ "$c" = 200 ] && ok "GET /declarations avec jeton -> 200" || ko "avec jeton attendu 200, recu $c"
c=$(code "$BASE/declarations" -H "Authorization: Bearer invalide.jeton.xxx"); [ "$c" = 401 ] && ok "jeton falsifie -> 401" || ko "jeton falsifie attendu 401, recu $c"

# 3b. MFA (TOTP) : setup refuse sans jeton, accepte avec jeton ; le compte n'est pas encore protege
c=$(code -X POST "$BASE/auth/mfa/setup"); [ "$c" = 401 ] && ok "MFA setup sans jeton -> 401" || ko "MFA setup sans jeton attendu 401, recu $c"
c=$(code -X POST "$BASE/auth/mfa/setup" -H "Authorization: Bearer $TOKEN"); [ "$c" = 200 ] && ok "MFA setup avec jeton -> 200" || ko "MFA setup avec jeton attendu 200, recu $c"

# 3c. Journal des acces (S67) transporte par RabbitMQ (S62) : la consultation de /declarations faite plus haut
#     par le compte de test arrive dans audit-service, avec l'IP d'origine. Lecture par l'administrateur.
if [ -n "${DOP_ADMIN_EMAIL:-}" ] && [ -n "${DOP_ADMIN_PASSWORD:-}" ]; then
  ADMIN_TOKEN=$(curl -s -X POST "$BASE/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$DOP_ADMIN_EMAIL\",\"password\":\"$DOP_ADMIN_PASSWORD\"}" \
    | python3 -c 'import sys,json; print(json.load(sys.stdin).get("accessToken",""))' 2>/dev/null)
  trouve=0
  for _ in $(seq 1 30); do
    n=$(curl -s "$BASE/audit/events?actor=$EMAIL" -H "Authorization: Bearer $ADMIN_TOKEN" \
      | python3 -c 'import sys,json; print(sum(1 for e in json.load(sys.stdin) if e.get("action")=="CONSULTATION" and e.get("sourceIp")))' 2>/dev/null)
    if [ "${n:-0}" -ge 1 ]; then trouve=1; break; fi
    sleep 1
  done
  [ "$trouve" = 1 ] && ok "journal d'audit : consultation de /declarations tracee avec l'IP (via RabbitMQ)" \
    || ko "journal d'audit : aucune consultation tracee pour le compte de test apres 30 s"
else
  echo "INFO - DOP_ADMIN_EMAIL / DOP_ADMIN_PASSWORD absents : verification du journal d'audit ignoree"
fi

# 3d. Pieces justificatives (S22/S23) : document-service verifie la declaration aupres de declaration-service
#     (relais du jeton) puis chiffre et stocke le PDF ; il le rend dechiffre a son proprietaire.
DECL_ID=$(curl -s -X POST "$BASE/declarations" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"type":"INITIALE"}' | python3 -c 'import sys,json; print(json.load(sys.stdin).get("id",""))' 2>/dev/null)
PIECE=$(mktemp); printf '%%PDF-1.4\n%%%%EOF\n' > "$PIECE"
PIECE_ID=$(curl -s -X POST "$BASE/document/declarations/$DECL_ID/pieces" -H "Authorization: Bearer $TOKEN" \
  -F "fichiers=@$PIECE;filename=smoke.pdf;type=application/pdf" \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)[0].get("id",""))' 2>/dev/null)
[ -n "$PIECE_ID" ] && ok "piece justificative deposee via document-service" || ko "depot de piece justificative (declaration $DECL_ID)"
if [ -n "$PIECE_ID" ] && curl -s "$BASE/document/declarations/$DECL_ID/pieces/$PIECE_ID" -H "Authorization: Bearer $TOKEN" | cmp -s - "$PIECE"; then
  ok "piece rendue dechiffree, identique a l'original"
else
  ko "piece telechargee differente de l'original"
fi
rm -f "$PIECE"

# 3e. Recepisse signe (S24) : le depot est annonce sur RabbitMQ ("declaration.soumise") et document-service
#     genere le recepisse PDF signe (PAdES) ; l'agent qui a depose le telecharge.
ANNEE=$(date +%Y)
curl -s -o /dev/null -X PATCH "$BASE/declarations/$DECL_ID/brouillon" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d "{\"anneeReference\":$ANNEE}"
curl -s -o /dev/null -X POST "$BASE/declarations/$DECL_ID/revenus" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"categorie":"TRAITEMENT_SALAIRE","source":"Test de fumee","montantAnnuel":1000}'
c=$(code -X POST "$BASE/declarations/$DECL_ID/soumission" -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"attestationSurLHonneur":true}')
[ "$c" = 200 ] && ok "declaration deposee (soumission 200)" || ko "soumission de la declaration $DECL_ID ($c)"
RECU=$(mktemp)
c=$(curl -s -o "$RECU" -w '%{http_code}' "$BASE/document/declarations/$DECL_ID/recepisse" -H "Authorization: Bearer $TOKEN")
if [ "$c" = 200 ] && [ "$(head -c 5 "$RECU")" = "%PDF-" ] && grep -aq '/ETSI.CAdES.detached' "$RECU"; then
  ok "recepisse PDF signe (PAdES) telecharge"
else
  ko "recepisse de la declaration $DECL_ID ($c)"
fi
rm -f "$RECU"

# 4. Seule la gateway est exposee : les services internes ne repondent pas depuis l'hote
for port in 8081 8082 8083; do
  c=$(code -m 2 "http://localhost:$port/actuator/health" || true)
  [ "$c" = 000 ] && ok "port $port non expose" || ko "port $port accessible depuis l'hote ($c)"
done

# 5. Rate limiting : une rafale doit produire au moins un HTTP 429
codes=$(curl -s -o /dev/null -w '%{http_code}\n' --parallel --parallel-max 60 "$BASE/assujettis/actuator/health?n=[1-400]" | sort | uniq -c | tr '\n' ' ')
echo "INFO - repartition des codes sur la rafale : $codes"
n429=$(echo "$codes" | grep -o '[0-9]* 429' | cut -d' ' -f1)
n429=${n429:-0}
[ "$n429" -ge 1 ] && ok "rate limiting actif ($n429 reponses 429)" || ko "aucun 429 sur une rafale de 400 requetes"

exit $fail
