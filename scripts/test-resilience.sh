#!/usr/bin/env bash
# S58 (NF-10) - Redemarrage independant des services : pannes provoquees sur la stack docker compose demarree
# (docker compose up -d --wait), verifiees via la gateway comme le ferait un utilisateur.
# Usage : scripts/test-resilience.sh [https://localhost:8443]
# Chaque scenario provoque une panne, verifie que le reste de la plateforme repond, puis mesure le retour a la normale.
# Resultats : lignes OK/FAIL, et un tableau Markdown dans $GITHUB_STEP_SUMMARY en CI. Voir docs/resilience.md.
set -uo pipefail
BASE="${1:-https://localhost:8443}"
FRONT="${FRONTEND_URL:-https://localhost:3000}"
# S57 : HTTPS uniquement (TLS 1.3). curl fait confiance a l'autorite de test de la stack : DOP_CA (chemin de son
# certificat), sinon celle copiee depuis la stack demarree (scripts/tls-ca.sh).
if [ -z "${DOP_CA:-}" ]; then
  DOP_CA="$(mktemp)"; trap 'rm -f "$DOP_CA"' EXIT
  "$(dirname "$0")/tls-ca.sh" "$DOP_CA" >/dev/null || exit 1
fi
export CURL_CA_BUNDLE="$DOP_CA"
DELAI_MAX=300          # secondes : redemarrage d'un service Java sur un runner charge
fail=0
RESUME=$(mktemp)
ok() { echo "OK   - $1"; }
ko() { echo "FAIL - $1"; fail=1; }
code() { curl -s -o /dev/null -m 10 -w '%{http_code}' "$@"; }
duree_ms() { curl -s -o /dev/null -m 10 -w '%{time_total}' "$@" | awk '{printf "%d", $1 * 1000}'; }
resultat() { echo "| $1 | $2 | $3 |" >> "$RESUME"; }   # scenario, resultat, mesure
sql() { docker compose exec -T postgres psql -U dop_admin -d "$1" -tAc "$2" 2>/dev/null | tr -d '[:space:]'; }
etat() { docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$1" 2>/dev/null; }
file_rabbitmq() {   # "messages consommateurs" d'une file
  docker compose exec -T rabbitmq rabbitmqctl -q list_queues name messages consumers 2>/dev/null \
    | awk -v f="$1" '$1 == f {print $2, $3}'
}

# Attend que la commande $2... reussisse, au plus $1 secondes ; ecrit la duree d'attente (s), code 1 si depasse.
attendre() {
  local max=$1 debut=$SECONDS; shift
  while [ $((SECONDS - debut)) -lt "$max" ]; do
    if "$@"; then echo $((SECONDS - debut)); return 0; fi
    sleep 1
  done
  echo "$max"; return 1
}
est_sain() { [ "$(etat "$1")" = healthy ]; }
# Tache ponctuelle terminee avec succes (tls-init, S57) : arretee, code 0, jamais relancee.
fini_ok() { [ "$(docker inspect -f '{{.State.Status}} {{.State.ExitCode}} {{.HostConfig.RestartPolicy.Name}}' "$1" 2>/dev/null)" = "exited 0 no" ]; }
repond() { local c; c=$(code "$@"); [ "$c" != 000 ] && [ "$c" != 502 ] && [ "$c" != 503 ] && [ "$c" != 504 ]; }
declarations_ok() { [ "$(code "$BASE/declarations" -H "Authorization: Bearer $TOKEN")" = 200 ]; }

# Compte de test (declarant) : ses requetes sont journalisees (evenements audit.* via RabbitMQ).
sleep 3   # le seau du rate limiting se remplit apres les tests precedents
EMAIL="resilience-$(date +%s)@example.com"; PASS="Resilience-Test-123!"
curl -s -o /dev/null -X POST "$BASE/auth/register" -H 'Content-Type: application/json' \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PASS\"}"
TOKEN=$(curl -s -X POST "$BASE/auth/login" -H 'Content-Type: application/json' \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PASS\"}" | python3 -c 'import sys,json; print(json.load(sys.stdin).get("accessToken",""))' 2>/dev/null)
[ -n "$TOKEN" ] || { echo "FAIL - compte de test : connexion impossible"; exit 1; }
journal() { sql audit "select count(*) from audit_event where actor = '$EMAIL' and action = 'CONSULTATION'"; }

# ---- 1. Panne franche d'un service : redemarrage automatique par Docker (restart: unless-stopped) ----
C=dop-notification
avant=$(docker inspect -f '{{.RestartCount}}' "$C")
pid=$(docker inspect -f '{{.State.Pid}}' "$C")
# SIGKILL depuis l'hote, comme un crash de la JVM ; "docker stop" ou "docker kill" desactiveraient le redemarrage.
sudo -n kill -9 "$pid" 2>/dev/null || docker exec "$C" sh -c 'kill -TERM 1'
sleep 1
c=$(code "$BASE/notification/mes-notifications" -H "Authorization: Bearer $TOKEN")
[ "$c" = 503 ] && ok "notification-service en panne : ses routes repondent 503 (pas 500)" \
  || ko "notification-service en panne : attendu 503, recu $c"
declarations_ok && ok "pendant la panne de notification-service, /declarations repond (200)" \
  || ko "pendant la panne de notification-service, /declarations ne repond plus"
t=$(attendre "$DELAI_MAX" repond "$BASE/notification/mes-notifications" -H "Authorization: Bearer $TOKEN")
apres=$(docker inspect -f '{{.RestartCount}}' "$C")
if [ "$apres" -gt "$avant" ] && [ "$(code "$BASE/notification/mes-notifications" -H "Authorization: Bearer $TOKEN")" = 200 ]; then
  ok "notification-service redemarre seul par Docker (redemarrages : $avant -> $apres), de nouveau joignable en ${t} s"
  resultat "Crash (SIGKILL) de notification-service" "redemarre seul par Docker ; les autres services repondent ; ses routes : 503" "de nouveau joignable en ${t} s"
else
  ko "notification-service non redemarre (redemarrages : $avant -> $apres)"
  resultat "Crash (SIGKILL) de notification-service" "ECHEC" "-"
fi
attendre "$DELAI_MAX" est_sain "$C" >/dev/null || ko "$C : healthcheck pas revenu a healthy"

# ---- 2. Arret d'un service : la plateforme continue, ses evenements l'attendent dans sa file ----
C=dop-audit
docker stop "$C" >/dev/null
avant_journal=$(journal)
n200=0
for _ in 1 2 3; do declarations_ok && n200=$((n200 + 1)); done
[ "$n200" = 3 ] && ok "audit-service arrete : les consultations de /declarations aboutissent (3/3)" \
  || ko "audit-service arrete : consultations de /declarations en echec ($n200/3)"
ms=$(duree_ms "$BASE/audit/events" -H "Authorization: Bearer $TOKEN")
entetes=$(curl -s -D - -o /dev/null -m 10 "$BASE/audit/events" -H "Authorization: Bearer $TOKEN" | tr -d '\r')
if echo "$entetes" | grep -q '^HTTP/[0-9.]* 503' && echo "$entetes" | grep -qi '^retry-after: 10'; then
  ok "route d'un service arrete : 503 avec Retry-After, en ${ms} ms"
else
  ko "route d'un service arrete : 503 et Retry-After attendus ($(echo "$entetes" | head -1))"
fi
sleep 3   # relais de la table d'envoi (1 s)
read -r messages consommateurs <<< "$(file_rabbitmq dop.audit)"
if [ "${consommateurs:-1}" = 0 ] && [ "${messages:-0}" -ge 3 ]; then
  ok "les entrees de journal attendent dans la file dop.audit ($messages message(s), aucun consommateur)"
else
  ko "file dop.audit pendant l'arret : ${messages:-?} message(s), ${consommateurs:-?} consommateur(s)"
fi
debut=$SECONDS
docker start "$C" >/dev/null
journal_complet() { [ "$(journal)" -ge $((avant_journal + 3)) ]; }
t=$(attendre "$DELAI_MAX" journal_complet)
if journal_complet; then
  ok "audit-service redemarre : les entrees en attente sont au journal ($(journal) consultation(s)), en ${t} s"
  resultat "Arret de audit-service" "declarations utilisables ; route /audit : 503 + Retry-After en ${ms} ms ; aucune entree de journal perdue" "file videe ${t} s apres le redemarrage"
else
  ko "entrees de journal manquantes apres le redemarrage d'audit-service ($(journal), attendu >= $((avant_journal + 3)))"
  resultat "Arret de audit-service" "ECHEC (entrees de journal manquantes)" "-"
fi
attendre "$DELAI_MAX" est_sain "$C" >/dev/null || ko "$C : healthcheck pas revenu a healthy"
echo "INFO - indisponibilite totale d'audit-service : $((SECONDS - debut)) s apres docker start"

# ---- 3. Broker arrete : services sains, evenements gardes dans la table d'envoi puis relayes ----
docker stop dop-rabbitmq >/dev/null
avant_journal=$(journal)
n200=0
for _ in 1 2 3; do declarations_ok && n200=$((n200 + 1)); done
[ "$n200" = 3 ] && ok "RabbitMQ arrete : /declarations repond (3/3)" || ko "RabbitMQ arrete : /declarations en echec ($n200/3)"
sleep 3
attente=$(sql declaration "select count(*) from evenements_sortants")
[ "${attente:-0}" -ge 3 ] && ok "RabbitMQ arrete : $attente evenement(s) garde(s) dans la table d'envoi de declaration-service" \
  || ko "RabbitMQ arrete : table d'envoi de declaration-service vide ($attente)"
sleep 32   # deux cycles de healthcheck (15 s) : RabbitMQ n'entre pas dans la sante des services
malades=""
for c in dop-auth dop-assujettis dop-declaration dop-document dop-workflow dop-notification dop-audit dop-gateway; do
  est_sain "$c" || malades="$malades $c"
done
[ -z "$malades" ] && ok "RabbitMQ arrete depuis 35 s : tous les services restent sains" || ko "services malades sans RabbitMQ :$malades"
docker start dop-rabbitmq >/dev/null
table_videe() { [ "$(sql declaration "select count(*) from evenements_sortants")" = 0 ]; }
t=$(attendre "$DELAI_MAX" table_videe)
t2=$(attendre "$DELAI_MAX" journal_complet)
if table_videe && journal_complet; then
  ok "RabbitMQ redemarre : table d'envoi videe en ${t} s, entrees de journal arrivees"
  resultat "Arret de RabbitMQ" "services sains, API utilisable ; evenements gardes dans les tables d'envoi, aucun perdu" "table d'envoi videe ${t} s apres le redemarrage"
else
  ko "RabbitMQ redemarre : table d'envoi ($(sql declaration "select count(*) from evenements_sortants")) ou journal incomplet"
  resultat "Arret de RabbitMQ" "ECHEC" "-"
fi
echo "INFO - journal complet ${t2} s apres la table d'envoi"
attendre "$DELAI_MAX" est_sain dop-rabbitmq >/dev/null || ko "dop-rabbitmq : healthcheck pas revenu a healthy"

# ---- 4. Redemarrage de PostgreSQL : les services retrouvent leur base sans redemarrer ----
docker restart dop-postgres >/dev/null
t=$(attendre "$DELAI_MAX" declarations_ok)
if declarations_ok; then
  ok "PostgreSQL redemarre : /declarations de nouveau servi en ${t} s, sans redemarrer declaration-service"
  resultat "Redemarrage de PostgreSQL" "les services se reconnectent seuls (pool de connexions)" "API de nouveau servie en ${t} s"
else
  ko "PostgreSQL redemarre : /declarations toujours en echec"
  resultat "Redemarrage de PostgreSQL" "ECHEC" "-"
fi
attendre "$DELAI_MAX" est_sain dop-postgres >/dev/null || ko "dop-postgres : healthcheck pas revenu a healthy"

# ---- 5. Redis arrete : le rate limiting est suspendu, l'API reste disponible ----
docker stop dop-redis >/dev/null
ms=$(duree_ms "$BASE/declarations" -H "Authorization: Bearer $TOKEN")
declarations_ok && ok "Redis arrete : /declarations repond (rate limiting suspendu), en ${ms} ms" \
  || ko "Redis arrete : /declarations ne repond plus"
docker start dop-redis >/dev/null
attendre 60 est_sain dop-redis >/dev/null || ko "dop-redis : healthcheck pas revenu a healthy"
resultat "Arret de Redis" "API disponible, rate limiting suspendu pendant la panne" "reponse en ${ms} ms"

# ---- 6. Redemarrage de la gateway : le frontend la retrouve (resolution DNS a chaque requete) ----
docker restart dop-gateway >/dev/null
c=$(code "$FRONT/")
[ "$c" = 200 ] && ok "gateway en redemarrage : le frontend sert toujours ses pages (200)" || ko "frontend pendant le redemarrage de la gateway ($c)"
front_ok() { [ "$(code "$FRONT/api/document/actuator/health")" = 200 ]; }
t=$(attendre "$DELAI_MAX" front_ok)
if front_ok; then
  ok "gateway redemarree : le frontend la retrouve (/api 200) en ${t} s, sans redemarrer nginx"
  resultat "Redemarrage de la gateway" "le frontend reste servi, puis retrouve la gateway sans redemarrage de nginx" "/api de nouveau servi en ${t} s"
else
  ko "gateway redemarree : /api du frontend toujours en echec"
  resultat "Redemarrage de la gateway" "ECHEC" "-"
fi
attendre "$DELAI_MAX" est_sain dop-gateway >/dev/null || ko "dop-gateway : healthcheck pas revenu a healthy"

# ---- 7. Annuaire et configuration arretes puis redemarres (S61) : l'API reste servie ----
# La gateway garde le dernier registre lu, chaque service la configuration lue a son demarrage. Au redemarrage,
# l'annuaire (vide) refuse les lectures pendant 15 s, le temps que chaque service se reinscrive (bail : 10 s).
inscrits() {   # nombre de services inscrits avec le statut UP ; mot de passe lu dans l'environnement du conteneur
  docker exec dop-discovery sh -c 'curl -fsS -u "eureka:$EUREKA_PASSWORD" -H "Accept: application/json" http://localhost:8761/eureka/apps' 2>/dev/null \
    | python3 -c 'import sys,json; a=json.load(sys.stdin)["applications"]["application"]; print(sum(any(i["status"] == "UP" for i in x["instance"]) for x in a))' 2>/dev/null
}
NB_SERVICES=11   # 10 services Java (gateway comprise) et scoring-service
tous_inscrits() { [ "$(inscrits)" = "$NB_SERVICES" ]; }
# Jeton neuf (15 min) : les scenarios precedents ont pu durer plusieurs minutes.
TOKEN=$(curl -s -X POST "$BASE/auth/login" -H 'Content-Type: application/json' \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PASS\"}" | python3 -c 'import sys,json; print(json.load(sys.stdin).get("accessToken",""))' 2>/dev/null)
# La gateway vient de redemarrer (scenario 6) : sa reinscription dans l'annuaire peut suivre de quelques secondes sa
# premiere reponse (10/11 observe une fois en CI). On attend donc les 11 inscriptions, au plus DELAI_MAX, avant la panne.
t=$(attendre "$DELAI_MAX" tous_inscrits)
tous_inscrits && ok "annuaire : les $NB_SERVICES services sont inscrits avant la panne (attente : ${t} s)" \
  || ko "annuaire avant la panne : $(inscrits)/$NB_SERVICES services inscrits apres ${t} s"
docker stop dop-discovery dop-config >/dev/null
sleep 15   # plus d'un renouvellement de bail (10 s) et deux lectures de l'annuaire par la gateway (5 s)
n200=0
for _ in 1 2 3; do declarations_ok && n200=$((n200 + 1)); done
[ "$n200" = 3 ] && ok "annuaire et configuration arretes : /declarations repond (3/3), la gateway garde le dernier registre lu" \
  || ko "annuaire et configuration arretes : /declarations en echec ($n200/3)"
docker start dop-discovery dop-config >/dev/null
debut=$SECONDS; total=0; echecs=0
until tous_inscrits || [ $((SECONDS - debut)) -ge "$DELAI_MAX" ]; do
  total=$((total + 1)); declarations_ok || echecs=$((echecs + 1))
  sleep 1
done
t=$((SECONDS - debut))
if tous_inscrits && declarations_ok; then
  ok "annuaire redemarre : les $NB_SERVICES services se sont reinscrits en ${t} s ; /declarations pendant ce temps : $echecs echec(s) sur $total"
  resultat "Arret de l'annuaire et de la configuration (S61)" "API servie pendant la panne (registre garde par la gateway) ; au redemarrage, $echecs echec(s) sur $total requetes" "services reinscrits en ${t} s"
else
  ko "annuaire redemarre : $(inscrits)/$NB_SERVICES services inscrits apres ${t} s"
  resultat "Arret de l'annuaire et de la configuration (S61)" "ECHEC" "-"
fi
attendre "$DELAI_MAX" est_sain dop-discovery >/dev/null || ko "dop-discovery : healthcheck pas revenu a healthy"
attendre "$DELAI_MAX" est_sain dop-config >/dev/null || ko "dop-config : healthcheck pas revenu a healthy"

# ---- Etat final : tous les conteneurs sains (tls-init : termine avec succes) ----
malades=$(docker ps -a --filter name=dop- --format '{{.Names}}' | while read -r c; do est_sain "$c" || fini_ok "$c" || echo "$c($(etat "$c"))"; done | tr '\n' ' ')
[ -z "${malades// /}" ] && ok "etat final : tous les conteneurs sont sains" || ko "etat final : $malades"

if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "### Resilience (S58, S61) : pannes provoquees"
    echo
    echo "| Scenario | Resultat | Mesure |"
    echo "|---|---|---|"
    cat "$RESUME"
  } >> "$GITHUB_STEP_SUMMARY"
fi
cat "$RESUME"
rm -f "$RESUME"
exit $fail
