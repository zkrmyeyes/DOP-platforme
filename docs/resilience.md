# Redémarrage indépendant des services (S58, NF-10)

Objectif : l'arrêt ou la panne d'un service n'interrompt pas les autres, et chaque service revient seul.
Ce document décrit les réglages de `docker-compose.yml`, le comportement attendu pour chaque type de panne et le test
automatique qui le vérifie à chaque exécution de la CI (job DAST).

## Healthchecks et politique de redémarrage

Chaque conteneur a un **healthcheck** et la politique **`restart: unless-stopped`** : Docker relance un conteneur
dont le processus s'arrête de lui-même (crash, erreur fatale). Seul un arrêt volontaire (`docker stop`,
`docker compose stop`) le laisse arrêté.

| Conteneur | Healthcheck | Intervalle | Démarrage toléré (`start_period`) |
|---|---|---|---|
| services Java (auth, assujettis, declaration, document, workflow, reconciliation, notification, audit, reporting) | `GET /actuator/health` (base de données comprise, broker exclu) | 15 s | 180 s |
| `config-service`, `discovery-service` (S61) | `GET /actuator/health`, ouvert sans mot de passe | 15 s | 180 s |
| `scoring-service` (Python) | `GET /health` | 15 s | 15 s |
| `api-gateway` | `GET /actuator/health` (Redis compris) | 15 s | 40 s |
| `frontend` (nginx) | `GET /` | 15 s | 10 s |
| `postgres` | `pg_isready` en TCP | 10 s | 30 s |
| `rabbitmq` | `rabbitmq-diagnostics ping` | 15 s | 30 s |
| `redis` | `redis-cli ping` | 10 s | - |

La santé d'un service ne dépend pas de RabbitMQ (`management.health.rabbit.enabled=false`) : le broker arrêté, un
service reste sain et continue de répondre, ses événements attendent dans sa table d'envoi (voir
[evenements.md](evenements.md)).

## Dépendances au démarrage

- Les services à base de données attendent que PostgreSQL soit **sain** (`depends_on: condition: service_healthy`).
- S61 : les services Java et la gateway attendent que `config-service` et `discovery-service` soient sains : ils lisent
  leur configuration au démarrage et refusent de démarrer sans elle (voir [configuration-centralisee.md](configuration-centralisee.md)).
- La gateway attend que Redis soit sain, mais seulement que les services soient **lancés**
  (`condition: service_started`). Avant S58, elle attendait qu'ils soient tous sains : un seul service en échec
  empêchait la gateway, donc toute la plateforme, de démarrer.
- Le frontend attend seulement le lancement de la gateway. nginx résout le nom `api-gateway` **à chaque requête**
  (DNS interne de Docker, `resolver 127.0.0.11`, cache de 10 s) et non une fois pour toutes au démarrage : il démarre
  sans la gateway et la retrouve après un redémarrage, même si elle change d'adresse.

## Comportement en cas de panne

| Panne | Ce qui continue | Ce que voit l'utilisateur | Retour à la normale |
|---|---|---|---|
| Un service s'arrête ou plante | tous les autres services et leurs routes | les routes du service arrêté répondent **503** avec `Retry-After: 10` (ou **502** si la connexion est coupée en pleine requête) : tout de suite si la connexion est refusée, en 3 s au plus (délai de connexion) si le conteneur arrêté ne répond plus du tout ; le frontend affiche « Le service est momentanément indisponible » | Docker relance un service planté ; les événements qui lui sont destinés l'attendent dans sa file RabbitMQ (durable) et sont traités à son retour |
| RabbitMQ s'arrête | tous les services, sains, et toute l'API | rien | les événements gardés dans les tables d'envoi partent au retour du broker, les consommateurs se reconnectent seuls |
| PostgreSQL redémarre | gateway, frontend, broker | erreurs pendant le redémarrage pour les services à base de données | les services se reconnectent seuls (pool de connexions), sans redémarrer |
| Redis s'arrête | toute l'API | réponses plus lentes de 0,5 s au plus | le rate limiting reprend au retour de Redis |
| La gateway redémarre | frontend (pages servies), services | l'API répond 502 via le frontend le temps du redémarrage | le frontend la retrouve sans redémarrer nginx |
| L'annuaire (`discovery-service`) s'arrête (S61) | toute l'API : la gateway garde le dernier registre lu | rien | les services se réinscrivent à leur renouvellement de bail suivant (10 s au plus) ; l'annuaire refuse les lectures pendant 15 s, le temps qu'ils soient tous revenus |
| Le serveur de configuration s'arrête (S61) | tous les services démarrés (configuration lue au démarrage) | rien | un service qui redémarre pendant la panne refuse de démarrer sans sa configuration ; Docker le relance jusqu'au retour de `config-service` |

Réglages de la gateway (S58) :
- `ServiceIndisponibleHandler` : un service injoignable (connexion refusée, nom absent du DNS de Docker, délai de
  connexion dépassé) ou absent de l'annuaire (S61 : arrêté proprement, il s'en retire) donne **503** au lieu d'un 500
  avec une trace d'erreur. Le journal de la gateway garde un simple
  avertissement (`Route workflow : service injoignable (...)`). Les autres erreurs gardent le traitement de Spring Boot.
- Délai de connexion aux services : 3 s. Délai de réponse : 60 s (au-delà, 504), pour qu'un service bloqué ne retienne
  pas la gateway indéfiniment.
- Redis : délai de commande de 500 ms. Avant S58, quand Redis s'arrêtait, **chaque requête attendait 60 s** (délai
  par défaut du client Lettuce, mesuré : 60,1 s) ; maintenant le rate limiter laisse passer la requête après 500 ms
  (mesuré : 0,55 s), puis reprend dès le retour de Redis.

## Test automatique

`scripts/test-resilience.sh` provoque les pannes sur la stack démarrée et vérifie, via la gateway, que le reste de la
plateforme répond puis que tout revient. La CI l'exécute dans le job DAST, après le test de fumée ; l'étape suivante
vérifie que chaque file RabbitMQ a retrouvé son consommateur et que les files de lettres mortes sont vides. Les mesures
sont publiées dans le résumé du job.

| Scénario | Vérifications |
|---|---|
| Crash de notification-service (`kill -9` de la JVM depuis l'hôte) | ses routes répondent 503 ; `/declarations` répond ; Docker le relance (compteur de redémarrages), il redevient joignable puis sain |
| Arrêt d'audit-service (`docker stop`) | les consultations de `/declarations` aboutissent ; `/audit/...` répond 503 avec `Retry-After` ; les entrées de journal attendent dans la file `dop.audit` (aucun consommateur) ; après `docker start`, elles arrivent toutes au journal |
| Arrêt de RabbitMQ | l'API répond ; les événements restent dans la table d'envoi ; après 35 s (deux cycles de healthcheck), tous les services sont encore sains ; au retour, la table d'envoi se vide et le journal est complet |
| Redémarrage de PostgreSQL | `/declarations` est de nouveau servi sans redémarrer declaration-service |
| Arrêt de Redis | `/declarations` répond (rate limiting suspendu) |
| Redémarrage de la gateway | le frontend sert toujours ses pages, puis `/api` fonctionne de nouveau sans redémarrer nginx |
| Arrêt de l'annuaire et du serveur de configuration (S61) | le test attend que les 11 services soient inscrits (la gateway vient de redémarrer), puis arrête l'annuaire et la configuration ; pendant 15 s d'arrêt, `/declarations` répond (3/3) ; après `docker start`, les 11 services se réinscrivent ; le nombre de requêtes en échec pendant ce temps est publié dans le résumé |
| Fin | tous les conteneurs sont sains |

### Résultat mesuré (CI, job DAST du 10/12/2026)

Tous les scénarios passent. Mesures relevées par le script sur le runner GitHub Actions (15 conteneurs) :

| Panne | Le reste de la plateforme | Retour à la normale |
|---|---|---|
| Crash (`kill -9`) de notification-service | `/declarations` répond ; ses routes répondent 503 | relancé par Docker (compteur de redémarrages 0 → 1), de nouveau joignable en **7 s** |
| Arrêt d'audit-service | 3 consultations de `/declarations` sur 3 aboutissent ; `/audit/...` répond 503 avec `Retry-After` en **3,0 s** (délai de connexion : le conteneur arrêté ne répond plus) | les 3 entrées de journal gardées dans la file `dop.audit` arrivent au journal **8 s** après `docker start` (service indisponible 12 s au total depuis le redémarrage) ; aucune perdue |
| Arrêt de RabbitMQ | 3 requêtes sur 3 répondent ; 3 événements gardés dans la table d'envoi de declaration-service ; tous les services restent sains pendant 35 s | table d'envoi vidée **6 s** après le redémarrage du broker, journal complet aussitôt |
| Redémarrage de PostgreSQL | gateway et frontend servis | `/declarations` de nouveau servi dès que PostgreSQL est prêt, sans redémarrer declaration-service |
| Arrêt de Redis | `/declarations` répond en **605 ms** (délai Redis de 500 ms, rate limiting suspendu) | rate limiting rétabli au retour de Redis |
| Redémarrage de la gateway | le frontend sert toujours ses pages | `/api` de nouveau servi via le frontend en **6 s**, sans redémarrer nginx |
| Fin | - | les 15 conteneurs sont sains ; l'étape suivante du job trouve un consommateur sur chaque file RabbitMQ et aucune lettre morte |

En local, sur une stack démarrée (`docker compose up -d --wait`) :

```bash
./scripts/test-resilience.sh https://localhost:8443
```

Le crash est provoqué par `sudo kill -9` ; sans `sudo`, le script arrête la JVM par un signal `TERM` envoyé dans le
conteneur, ce qui déclenche aussi la politique de redémarrage. `docker kill` ne convient pas : Docker le traite
comme un arrêt volontaire et ne relance pas le conteneur.

## Limites du démonstrateur

- **Un seul serveur PostgreSQL** (une base par service, S59) : son arrêt touche tous les services à base de données.
  En production : un serveur par service, ou un cluster haute disponibilité.
- **Un seul nœud RabbitMQ et un seul Redis** : sans perte de données ni blocage (tables d'envoi, files durables,
  rate limiting suspendu), mais sans redondance.
- **Un seul annuaire et un seul serveur de configuration** (S61) : leur arrêt ne coupe pas l'API, mais aucun service
  ne peut redémarrer sans `config-service`.
- Docker relance un conteneur **planté**, pas un conteneur **malsain** (healthcheck en échec) : c'est le rôle d'un
  orchestrateur (Kubernetes : sondes de vivacité). Le healthcheck sert ici à l'ordre de démarrage et à la supervision.
- Un seul exemplaire de chaque service : pendant son redémarrage, ses routes répondent 503. Plusieurs exemplaires
  derrière la gateway supprimeraient cette coupure ; les tâches planifiées y sont prêtes (mises à jour conditionnelles,
  S29 et S37).
