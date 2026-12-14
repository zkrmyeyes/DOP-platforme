#!/usr/bin/env bash
# Test de fumee de la stack docker compose, via la gateway (seul point d'entree).
# Usage : scripts/smoke-test.sh [https://localhost:8443]
set -uo pipefail
BASE="${1:-https://localhost:8443}"
fail=0
# S57 : HTTPS uniquement (TLS 1.3). curl fait confiance a l'autorite de test de la stack : DOP_CA (chemin de son
# certificat), sinon celle copiee depuis la stack demarree (scripts/tls-ca.sh).
if [ -z "${DOP_CA:-}" ]; then
  DOP_CA="$(mktemp)"; trap 'rm -f "$DOP_CA"' EXIT
  "$(dirname "$0")/tls-ca.sh" "$DOP_CA" >/dev/null || exit 1
fi
export CURL_CA_BUNDLE="$DOP_CA"
ok()  { echo "OK   - $1"; }
ko()  { echo "FAIL - $1"; fail=1; }
# Git Bash (Windows) : le curl de Windows ne comprend pas un chemin /tmp/... place dans un argument (-F "f=@...") ;
# cygpath le convertit, et ne change rien ailleurs.
chemin_curl() { cygpath -w "$1" 2>/dev/null || printf '%s' "$1"; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

# Code TOTP courant (RFC 6238 : HMAC-SHA1, 30 s, 6 chiffres) pour un secret Base32.
totp() {
  python3 -c 'import base64,hmac,struct,sys,time
s=sys.argv[1].upper(); k=base64.b32decode(s+"="*(-len(s)%8))
h=hmac.new(k,struct.pack(">Q",int(time.time())//30),"sha1").digest(); o=h[-1]&15
print("%06d"%((struct.unpack(">I",h[o:o+4])[0]&0x7fffffff)%1000000))' "$1"
}

# Connexion qui gere la double authentification (S64) ; ecrit le jeton d'acces (vide en cas d'echec).
#   $1 e-mail, $2 mot de passe, $3 (facultatif) fichier ou garder le secret TOTP entre deux executions.
# Premiere connexion d'un role a MFA obligatoire : enrolement puis activation. MFA deja actif : code calcule
# depuis le secret garde ; sans lui, rien n'est ecrit (compte enrole ailleurs, par exemple sur un telephone).
connexion() {
  local rep mfa secret jeton
  rep=$(curl -s -X POST "$BASE/auth/login" -H 'Content-Type: application/json' -d "{\"email\":\"$1\",\"password\":\"$2\"}")
  jeton=$(printf '%s' "$rep" | python3 -c 'import sys,json; print(json.load(sys.stdin).get("accessToken") or "")' 2>/dev/null)
  if [ -n "$jeton" ]; then echo "$jeton"; return; fi
  mfa=$(printf '%s' "$rep" | python3 -c 'import sys,json; print(json.load(sys.stdin).get("mfaToken") or "")' 2>/dev/null)
  [ -n "$mfa" ] || return
  if printf '%s' "$rep" | grep -q '"mfaSetupRequired":true'; then
    secret=$(curl -s -X POST "$BASE/auth/mfa/enrolement" -H 'Content-Type: application/json' -d "{\"mfaToken\":\"$mfa\"}" \
      | python3 -c 'import sys,json; print(json.load(sys.stdin).get("secret") or "")' 2>/dev/null)
    [ -n "$secret" ] || return
    if [ -n "${3:-}" ]; then (umask 077; mkdir -p "$(dirname "$3")"; printf '%s\n' "$secret" > "$3"); fi
    curl -s -X POST "$BASE/auth/mfa/enrolement/activation" -H 'Content-Type: application/json' \
      -d "{\"mfaToken\":\"$mfa\",\"code\":\"$(totp "$secret")\"}" \
      | python3 -c 'import sys,json; print(json.load(sys.stdin).get("accessToken") or "")' 2>/dev/null
    return
  fi
  [ -n "${3:-}" ] && [ -s "$3" ] || return
  secret=$(cat "$3")
  for _ in 1 2; do   # un code deja utilise est refuse (rejeu) : on attend alors le pas de 30 s suivant
    jeton=$(curl -s -X POST "$BASE/auth/mfa/verify" -H 'Content-Type: application/json' \
      -d "{\"mfaToken\":\"$mfa\",\"code\":\"$(totp "$secret")\"}" \
      | python3 -c 'import sys,json; print(json.load(sys.stdin).get("accessToken") or "")' 2>/dev/null)
    if [ -n "$jeton" ]; then echo "$jeton"; return; fi
    sleep $((31 - $(date +%s) % 30))
  done
}

# 1. La gateway route vers les services (sante via StripPrefix ; /assujettis est transmis tel quel)
c=$(code "$BASE/document/actuator/health"); [ "$c" = 200 ] && ok "gateway -> document-service (health 200)" || ko "gateway -> document health ($c)"
c=$(code "$BASE/assujettis/me/verification"); [ "$c" = 401 ] && ok "gateway -> assujettis-service (401 sans jeton)" || ko "gateway -> assujettis ($c)"

# 1b. Frontend (nginx) : page servie et proxy /api -> gateway (meme origine, sans CORS)
FRONT="${FRONTEND_URL:-https://localhost:3000}"
c=$(code "$FRONT/"); [ "$c" = 200 ] && ok "frontend sert la page d'accueil (200)" || ko "frontend / ($c)"
c=$(code "$FRONT/api/document/actuator/health"); [ "$c" = 200 ] && ok "frontend /api -> gateway -> document-service (200)" || ko "proxy /api ($c)"
c=$(code "$FRONT/une-route-spa"); [ "$c" = 200 ] && ok "routage SPA (index.html en repli)" || ko "repli SPA ($c)"

# 2. Inscription + connexion (auth-service)
EMAIL="smoke-$(date +%s)@example.com"; PASS="Smoke-Test-123!"
c=$(code -X POST "$BASE/auth/register" -H 'Content-Type: application/json' -d "{\"email\":\"$EMAIL\",\"password\":\"$PASS\"}")
[ "$c" = 200 ] || [ "$c" = 201 ] && ok "register ($c)" || ko "register ($c)"
TOKEN=$(curl -s -X POST "$BASE/auth/login" -H 'Content-Type: application/json' \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PASS\"}" | python3 -c 'import sys,json; print(json.load(sys.stdin).get("accessToken",""))' 2>/dev/null)
[ -n "$TOKEN" ] && ok "login : JWT recu" || ko "login : pas de JWT"
c=$(code "$BASE/assujettis/me/verification" -H "Authorization: Bearer $TOKEN")
[ "$c" = 200 ] && ok "verification de l'agent sur la liste des assujettis (200)" || ko "GET /assujettis/me/verification ($c)"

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
  # S64 : l'administrateur s'enrole au MFA a sa premiere connexion ; le secret est garde hors du depot (umask 077)
  ADMIN_TOTP="${XDG_STATE_HOME:-$HOME/.local/state}/dop-smoke/$DOP_ADMIN_EMAIL.totp"
  ADMIN_TOKEN=$(connexion "$DOP_ADMIN_EMAIL" "$DOP_ADMIN_PASSWORD" "$ADMIN_TOTP")
  if [ -n "$ADMIN_TOKEN" ]; then
    ok "administrateur connecte avec la double authentification (S64)"
  elif [ -n "${CI:-}" ]; then
    ko "connexion de l'administrateur (mot de passe, enrolement ou code MFA)"
  else
    echo "INFO - administrateur non connecte (enrole au MFA hors de ce script ?) : verifications de l'administrateur ignorees"
  fi
  if [ -n "$ADMIN_TOKEN" ]; then
    trouve=0
    for _ in $(seq 1 30); do
      n=$(curl -s "$BASE/audit/events?actor=$EMAIL" -H "Authorization: Bearer $ADMIN_TOKEN" \
        | python3 -c 'import sys,json; print(sum(1 for e in json.load(sys.stdin) if e.get("action")=="CONSULTATION" and e.get("sourceIp")))' 2>/dev/null)
      if [ "${n:-0}" -ge 1 ]; then trouve=1; break; fi
      sleep 1
    done
    [ "$trouve" = 1 ] && ok "journal d'audit : consultation de /declarations tracee avec l'IP (via RabbitMQ)" \
      || ko "journal d'audit : aucune consultation tracee pour le compte de test apres 30 s"
  fi
else
  echo "INFO - DOP_ADMIN_EMAIL / DOP_ADMIN_PASSWORD absents : verification du journal d'audit ignoree"
fi

# 3d. Pieces justificatives (S22/S23) : document-service verifie la declaration aupres de declaration-service
#     (relais du jeton) puis chiffre et stocke le PDF ; il le rend dechiffre a son proprietaire.
DECL_ID=$(curl -s -X POST "$BASE/declarations" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"type":"INITIALE"}' | python3 -c 'import sys,json; print(json.load(sys.stdin).get("id",""))' 2>/dev/null)
PIECE=$(mktemp); printf '%%PDF-1.4\n%%%%EOF\n' > "$PIECE"
PIECE_ID=$(curl -s -X POST "$BASE/document/declarations/$DECL_ID/pieces" -H "Authorization: Bearer $TOKEN" \
  -F "fichiers=@$(chemin_curl "$PIECE");filename=smoke.pdf;type=application/pdf" \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)[0].get("id",""))' 2>/dev/null)
[ -n "$PIECE_ID" ] && ok "piece justificative deposee via document-service" || ko "depot de piece justificative (declaration $DECL_ID)"
if [ -n "$PIECE_ID" ] && curl -s "$BASE/document/declarations/$DECL_ID/pieces/$PIECE_ID" -H "Authorization: Bearer $TOKEN" | cmp -s - "$PIECE"; then
  ok "piece rendue dechiffree, identique a l'original"
else
  ko "piece telechargee differente de l'original"
fi
rm -f "$PIECE"

# 3e. Liste validee (S69/S70) puis depot et recepisse signe (S24). Un compte de test recoit le role "autorite de
#     tutelle" (attribue par l'administrateur), inscrit l'agent de test sur une liste et la valide. L'agent depose :
#     le depot est annonce sur RabbitMQ ("declaration.soumise") et document-service genere le recepisse PAdES.
json_champ() { python3 -c 'import sys,json; d=json.load(sys.stdin); print(d.get(sys.argv[1], "") if isinstance(d, dict) else "")' "$1" 2>/dev/null; }
if [ -n "${ADMIN_TOKEN:-}" ]; then
  TUT_EMAIL="smoke-tutelle-$(date +%s)@example.com"
  curl -s -o /dev/null -X POST "$BASE/auth/register" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$TUT_EMAIL\",\"password\":\"$PASS\"}"
  TUT_ID=$(curl -s "$BASE/auth/users" -H "Authorization: Bearer $ADMIN_TOKEN" | CIBLE="$TUT_EMAIL" python3 -c \
    'import os,sys,json; print(next((u["id"] for u in json.load(sys.stdin) if u["email"]==os.environ["CIBLE"]), ""))' 2>/dev/null)
  curl -s -o /dev/null -X PUT "$BASE/auth/users/$TUT_ID/role" -H "Authorization: Bearer $ADMIN_TOKEN" \
    -H 'Content-Type: application/json' -d '{"role":"AUTORITE_TUTELLE"}'
  TUT_TOKEN=$(curl -s -X POST "$BASE/auth/login" -H 'Content-Type: application/json' \
    -d "{\"email\":\"$TUT_EMAIL\",\"password\":\"$PASS\"}" | json_champ accessToken)
  CIN="SM$(date +%s | tail -c 7)"
  LISTE_ID=$(curl -s -X POST "$BASE/assujettis" -H "Authorization: Bearer $TUT_TOKEN" -H 'Content-Type: application/json' \
    -d "{\"cin\":\"$CIN\",\"nom\":\"Fumee\",\"prenom\":\"Test\",\"email\":\"$EMAIL\",\"fonction\":\"Chef de service\",
\"organisme\":\"Ministere de test\",\"dateEntreeFonction\":\"2025-01-15\",\"categorie\":\"FONCTIONNAIRE_ETAT\",
\"ressort\":\"CRC_RABAT\"}" | json_champ importId)
  [ -n "$LISTE_ID" ] && ok "agent de test inscrit sur une liste par l'autorite de tutelle (S69)" || ko "inscription sur la liste"

  ANNEE=$(date +%Y)
  curl -s -o /dev/null -X PATCH "$BASE/declarations/$DECL_ID/brouillon" -H "Authorization: Bearer $TOKEN" \
    -H 'Content-Type: application/json' -d "{\"anneeReference\":$ANNEE}"
  curl -s -o /dev/null -X POST "$BASE/declarations/$DECL_ID/revenus" -H "Authorization: Bearer $TOKEN" \
    -H 'Content-Type: application/json' -d '{"categorie":"TRAITEMENT_SALAIRE","source":"Test de fumee","montantAnnuel":1000}'
  soumettre() { code -X POST "$BASE/declarations/$DECL_ID/soumission" -H "Authorization: Bearer $TOKEN" \
    -H 'Content-Type: application/json' -d '{"attestationSurLHonneur":true}'; }
  c=$(soumettre)
  [ "$c" = 409 ] && ok "depot refuse tant que la liste n'est pas validee (409, S70)" || ko "depot avant validation : attendu 409, recu $c"

  c=$(code -X POST "$BASE/assujettis/imports/$LISTE_ID/validation" -H "Authorization: Bearer $TUT_TOKEN")
  [ "$c" = 200 ] && ok "liste validee par l'autorite de tutelle (S70)" || ko "validation de la liste $LISTE_ID ($c)"
  c=$(soumettre)
  [ "$c" = 200 ] && ok "declaration deposee apres validation de la liste (200)" || ko "soumission de la declaration $DECL_ID ($c)"

  RECU=$(mktemp)
  c=$(curl -s -o "$RECU" -w '%{http_code}' "$BASE/document/declarations/$DECL_ID/recepisse" -H "Authorization: Bearer $TOKEN")
  if [ "$c" = 200 ] && [ "$(head -c 5 "$RECU")" = "%PDF-" ] && grep -aq '/ETSI.CAdES.detached' "$RECU"; then
    ok "recepisse PDF signe (PAdES) telecharge"
  else
    ko "recepisse de la declaration $DECL_ID ($c)"
  fi
  rm -f "$RECU"

  # 3e bis. S38 : le depot annonce sur RabbitMQ cree une notification de confirmation (centre de notifications, S49)
  notif=""
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    notif=$(curl -s "$BASE/notification/mes-notifications" -H "Authorization: Bearer $TOKEN" | python3 -c \
      'import sys,json; print(next((n["type"] for n in json.load(sys.stdin) if n["type"]=="DEPOT_CONFIRME"), ""))' 2>/dev/null)
    [ "$notif" = DEPOT_CONFIRME ] && break
    sleep 1
  done
  [ "$notif" = DEPOT_CONFIRME ] && ok "notification de confirmation du depot (S38)" || ko "aucune notification de depot (S38)"

  # 3f. Dossier de suivi (S25 a S30, S72). Le depot annonce sur RabbitMQ ouvre un dossier dans workflow-service, affecte
  #     a la juridiction de l'agent (CRC_RABAT). Un magistrat de ce ressort ouvre l'examen, lit la declaration, emet
  #     une observation a laquelle l'agent repond, puis clot le dossier ; un magistrat d'un autre ressort ne voit ni
  #     le dossier ni la declaration.
  sleep 2   # le seau du rate limiting (20 requetes, 10/s) se remplit avant cette serie d'appels
  creer_magistrat() {   # $1 = ressort ; ecrit le jeton du magistrat cree
    local mail id
    mail="smoke-juge-$(echo "$1" | tr 'A-Z_' 'a-z-')-$(date +%s)@example.com"
    curl -s -o /dev/null -X POST "$BASE/auth/register" -H 'Content-Type: application/json' \
      -d "{\"email\":\"$mail\",\"password\":\"$PASS\"}"
    id=$(curl -s "$BASE/auth/users" -H "Authorization: Bearer $ADMIN_TOKEN" | CIBLE="$mail" python3 -c \
      'import os,sys,json; print(next((u["id"] for u in json.load(sys.stdin) if u["email"]==os.environ["CIBLE"]), ""))' 2>/dev/null)
    curl -s -o /dev/null -X PUT "$BASE/auth/users/$id/role" -H "Authorization: Bearer $ADMIN_TOKEN" \
      -H 'Content-Type: application/json' -d '{"role":"MAGISTRAT"}'
    curl -s -o /dev/null -X PUT "$BASE/auth/users/$id/ressort" -H "Authorization: Bearer $ADMIN_TOKEN" \
      -H 'Content-Type: application/json' -d "{\"ressort\":\"$1\"}"
    connexion "$mail" "$PASS"   # premiere connexion : enrolement MFA obligatoire (S64)
  }
  JUGE_TOKEN=$(creer_magistrat CRC_RABAT)
  JUGE_FES_TOKEN=$(creer_magistrat CRC_FES)
  [ -n "$JUGE_TOKEN" ] && [ -n "$JUGE_FES_TOKEN" ] && ok "magistrats : MFA active a la premiere connexion (S64)" \
    || ko "magistrats : enrolement MFA a la premiere connexion"
  DOSSIER_ID=""
  for _ in $(seq 1 30); do
    DOSSIER_ID=$(curl -s "$BASE/workflow/dossiers?taille=100" -H "Authorization: Bearer $JUGE_TOKEN" | DECL="$DECL_ID" \
      python3 -c 'import os,sys,json; print(next((d["id"] for d in json.load(sys.stdin)["dossiers"] if str(d["declarationId"])==os.environ["DECL"]), ""))' 2>/dev/null)
    [ -n "$DOSSIER_ID" ] && break
    sleep 1
  done
  [ -n "$DOSSIER_ID" ] && ok "dossier de suivi ouvert au depot, affecte au ressort CRC_RABAT (S25, via RabbitMQ)" \
    || ko "aucun dossier de suivi pour la declaration $DECL_ID apres 30 s"
  # S31 : le depot est aussi rapproche des donnees des administrations (DGI, ANCFCC, NARSA ; connecteurs simules) par
  #       reconciliation-service, qui lit l'identite de l'agent et le contenu de la declaration par des appels
  #       internes (compte de service), puis rattache le resultat au dossier. L'agent de test est inconnu des
  #       administrations : trois sources interrogees, aucun ecart. Les points d'entree internes ne passent pas la gateway.
  RAPPROCHEMENT=""
  for _ in $(seq 1 30); do
    RAPPROCHEMENT=$(curl -s "$BASE/workflow/dossiers/$DOSSIER_ID/rapprochement" -H "Authorization: Bearer $JUGE_TOKEN" \
      | python3 -c 'import sys,json; d=json.load(sys.stdin); print(",".join(sorted(s["code"] for s in d["sources"])) + " : " + str(d["nombreEcarts"]) if d["effectue"] else "")' 2>/dev/null)
    [ -n "$RAPPROCHEMENT" ] && break
    sleep 1
  done
  [ "$RAPPROCHEMENT" = "ANCFCC,DGI,NARSA : 0" ] \
    && ok "rapprochement avec la DGI, l'ANCFCC et la NARSA rattache au dossier, aucun ecart (S31, via RabbitMQ)" \
    || ko "rapprochement du dossier $DOSSIER_ID : attendu 'ANCFCC,DGI,NARSA : 0', recu '${RAPPROCHEMENT:-rien apres 30 s}'"
  c=$(code -X POST "$BASE/workflow/interne/rapprochements" -H "Authorization: Bearer $JUGE_TOKEN" \
    -H 'Content-Type: application/json' -d '{}')
  [ "$c" = 404 ] && ok "points d'entree internes non routes par la gateway (404)" \
    || ko "point d'entree interne joint par la gateway : attendu 404, recu $c"
  # S34/S35 : score de risque calcule avec le rapprochement (scoring-service, modele entraine sur des donnees
  #           synthetiques), liste du ressort triable par score decroissant, scoring injoignable depuis la gateway.
  RISQUE=$(curl -s "$BASE/workflow/dossiers/$DOSSIER_ID/rapprochement" -H "Authorization: Bearer $JUGE_TOKEN" \
    | python3 -c 'import sys,json; r=json.load(sys.stdin).get("risque") or {}; s=r.get("score"); print("%d/100 %s (%s)" % (s, r["niveau"], r["modele"]) if isinstance(s, int) and 0 <= s <= 100 and r.get("niveau") in ("FAIBLE","MOYEN","ELEVE") else "")' 2>/dev/null)
  [ -n "$RISQUE" ] && ok "score de risque de la declaration : $RISQUE (S34)" \
    || ko "score de risque absent du rapprochement du dossier $DOSSIER_ID"
  TRI=$(curl -s "$BASE/workflow/dossiers?tri=risque&taille=100" -H "Authorization: Bearer $JUGE_TOKEN" \
    | python3 -c 'import sys,json; s=[d["scoreRisque"] for d in json.load(sys.stdin)["dossiers"]]; n=[x for x in s if x is not None]; print("ok" if s and n == sorted(n, reverse=True) and s[:len(n)] == n else "")' 2>/dev/null)
  [ "$TRI" = ok ] && ok "dossiers du ressort tries par score de risque decroissant (S35)" \
    || ko "tri des dossiers par risque (GET /workflow/dossiers?tri=risque)"
  c=$(code -X POST "$BASE/scoring/interne/score" -H 'Content-Type: application/json' -d '{}')
  [ "$c" = 404 ] && ok "score de risque non joignable depuis la gateway (404)" \
    || ko "scoring-service joint par la gateway : attendu 404, recu $c"
  c=$(code "$BASE/workflow/dossiers/$DOSSIER_ID" -H "Authorization: Bearer $JUGE_FES_TOKEN")
  [ "$c" = 404 ] && ok "dossier invisible pour un magistrat d'un autre ressort (404)" || ko "dossier vu hors ressort ($c)"
  c=$(code -X POST "$BASE/workflow/dossiers/$DOSSIER_ID/examen" -H "Authorization: Bearer $JUGE_TOKEN")
  [ "$c" = 200 ] && ok "examen ouvert par le magistrat du ressort : statut En examen (S26)" || ko "examen du dossier ($c)"
  c=$(code "$BASE/declarations/examen/$DECL_ID" -H "Authorization: Bearer $JUGE_TOKEN")
  [ "$c" = 200 ] && ok "vue detaillee de la declaration pour le magistrat (S26)" || ko "vue magistrat de la declaration ($c)"
  c=$(code "$BASE/declarations/examen/$DECL_ID" -H "Authorization: Bearer $JUGE_FES_TOKEN")
  [ "$c" = 404 ] && ok "declaration invisible pour un autre ressort (404)" || ko "declaration vue hors ressort ($c)"

  # S27/S28 : observation du magistrat (delai de 60 jours), lue et repondue par le declarant dans son espace
  sleep 1
  OBS_ID=$(curl -s -X POST "$BASE/workflow/dossiers/$DOSSIER_ID/observations" -H "Authorization: Bearer $JUGE_TOKEN" \
    -H 'Content-Type: application/json' -d '{"texte":"Preciser la source du revenu declare (test de fumee)"}' \
    | python3 -c 'import sys,json; print(json.load(sys.stdin)["observations"][-1]["id"])' 2>/dev/null)
  [ -n "$OBS_ID" ] && ok "observation emise, delai de reponse declenche (S27)" || ko "observation sur le dossier $DOSSIER_ID"
  ECHEANCE=$(curl -s "$BASE/workflow/mes-dossiers/$DOSSIER_ID" -H "Authorization: Bearer $TOKEN" \
    | python3 -c 'import sys,json; print(json.load(sys.stdin)["observations"][0]["echeance"])' 2>/dev/null)
  [ -n "$ECHEANCE" ] && ok "le declarant lit l'observation, reponse attendue au plus tard le $ECHEANCE" \
    || ko "observation invisible dans l'espace du declarant"
  c=$(code -X POST "$BASE/workflow/mes-dossiers/$DOSSIER_ID/observations/$OBS_ID/reponse" -H "Authorization: Bearer $TOKEN" \
    -H 'Content-Type: application/json' -d '{"texte":"Salaire verse par le ministere (test de fumee)"}')
  [ "$c" = 200 ] && ok "reponse horodatee du declarant (S28)" || ko "reponse a l'observation $OBS_ID ($c)"
  c=$(code -X POST "$BASE/workflow/dossiers/$DOSSIER_ID/cloture" -H "Authorization: Bearer $JUGE_TOKEN" \
    -H 'Content-Type: application/json' -d '{"motif":"Declaration conforme (test de fumee)"}')
  [ "$c" = 200 ] && ok "dossier cloture (S30)" || ko "cloture du dossier ($c)"
  c=$(code -X POST "$BASE/workflow/dossiers/$DOSSIER_ID/examen" -H "Authorization: Bearer $JUGE_TOKEN")
  [ "$c" = 409 ] && ok "dossier cloture non modifiable (409)" || ko "action sur un dossier cloture : attendu 409, recu $c"
  # S72 : la transmission au parquet exige une mise en demeure sans regularisation (S29, apres 60 jours) : 409 ici.
  c=$(code -X POST "$BASE/workflow/dossiers/$DOSSIER_ID/transmission-parquet" -H "Authorization: Bearer $JUGE_TOKEN" \
    -H 'Content-Type: application/json' -d '{"motif":"Defaut de regularisation (test de fumee)"}')
  [ "$c" = 409 ] && ok "transmission au parquet refusee sans mise en demeure (409)" \
    || ko "transmission au parquet d'un dossier cloture : attendu 409, recu $c"

  # 3g. Parametres legaux (S73) : lus par tout utilisateur connecte, modifiables par l'administrateur seul.
  for p in assujettis declarations workflow; do
    c=$(code "$BASE/$p/parametres-legaux" -H "Authorization: Bearer $TOKEN")
    [ "$c" = 200 ] && ok "delais legaux lisibles ($p)" || ko "lecture des delais legaux de $p ($c)"
  done
  c=$(code -X PUT "$BASE/workflow/parametres-legaux/DELAI_REPONSE_OBSERVATION" -H "Authorization: Bearer $TOKEN" \
    -H 'Content-Type: application/json' -d '{"valeur":1}')
  [ "$c" = 403 ] && ok "un declarant ne modifie pas un delai legal (403)" || ko "modification d'un delai par un declarant : $c"
  # Valeur inchangee (60 jours) : verifie l'ecriture par l'administrateur sans modifier le comportement.
  c=$(code -X PUT "$BASE/workflow/parametres-legaux/DELAI_REPONSE_OBSERVATION" -H "Authorization: Bearer $ADMIN_TOKEN" \
    -H 'Content-Type: application/json' -d '{"valeur":60}')
  [ "$c" = 200 ] && ok "delai legal enregistre par l'administrateur (S73)" || ko "modification d'un delai par l'administrateur ($c)"
else
  echo "INFO - compte administrateur absent : liste validee, depot, recepisse et dossier de suivi non verifies"
fi

# 4. Seule la gateway est exposee (en HTTPS sur 8443, plus en HTTP sur 8080) : les services internes ne repondent pas
#    depuis l'hote
for port in 8080 8081 8082 8083; do
  c=$(code -m 2 "http://localhost:$port/actuator/health" || true)
  [ "$c" = 000 ] && ok "port $port non expose" || ko "port $port accessible depuis l'hote ($c)"
done

# 5. Rate limiting : une rafale doit produire au moins un HTTP 429
codes=$(curl -s -o /dev/null -w '%{http_code}\n' --parallel --parallel-max 60 "$BASE/document/actuator/health?n=[1-400]" | sort | uniq -c | tr '\n' ' ')
echo "INFO - repartition des codes sur la rafale : $codes"
n429=$(echo "$codes" | grep -o '[0-9]* 429' | cut -d' ' -f1)
n429=${n429:-0}
[ "$n429" -ge 1 ] && ok "rate limiting actif ($n429 reponses 429)" || ko "aucun 429 sur une rafale de 400 requetes"

exit $fail
