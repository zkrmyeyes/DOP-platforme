# Annuaire des services et configuration centralisée (S61)

Critère d'acceptation (DODP-75, S61) : « services enregistrés ; config centralisée ; aucun secret versionné ».

Deux services d'infrastructure s'ajoutent à la plateforme dans `docker-compose.yml`, sur le réseau isolé `dop-net`
(aucun port publié, S57) :

| Service | Port | Rôle |
|---|---|---|
| `config-service` | 8888 | Spring Cloud Config : sert à chaque service Java le dossier versionné `config-repo/` |
| `discovery-service` | 8761 | Eureka : annuaire où chaque service s'inscrit et où la gateway trouve les services |

```mermaid
flowchart LR
    env[".env (jamais versionné)<br/>mots de passe, clés"] -.variables d'environnement.-> S
    repo["config-repo/ (versionné)<br/>adresses, routes, réglages<br/>secrets = ${VARIABLES}"] --> C[config-service]
    C -- "1. configuration au démarrage<br/>(compte config)" --> S["services Java<br/>(auth, assujettis, ...)"]
    S -- "2. inscription, bail renouvelé<br/>toutes les 10 s (compte eureka)" --> D[discovery-service]
    P[scoring-service<br/>Python] -- "inscription par l'API REST" --> D
    G[api-gateway] -- "3. lit l'annuaire<br/>toutes les 5 s" --> D
    G -- "4. lb://nom-du-service" --> S
```

## Configuration centralisée : `config-repo/`

Au démarrage, chaque service Java lit sa configuration dans `config-service`, qui sert le dossier `config-repo/` du
dépôt (monté en lecture seule sur `/config-repo`) :

| Fichier | Contenu | Reçu par |
|---|---|---|
| `application.yml` | inscription dans l'annuaire (adresse, bail), adresse du broker RabbitMQ | tous les services Java |
| `<nom-du-service>.yml` | adresse et compte de sa base PostgreSQL (S59), adresses des services qu'il appelle | ce service |
| `api-gateway.yml` | routes vers les services de l'annuaire (`lb://`), rate limiting, Redis | la gateway |

Ordre de priorité, du plus fort au plus faible : variables d'environnement du conteneur, `config-repo/<service>.yml`,
`config-repo/application.yml`, puis l'`application.yml` embarqué dans le service. Ce dernier garde des valeurs pour
les tests et le lancement local ; dans docker compose, `config-repo/` les remplace.

Ce qui est sorti de `docker-compose.yml` pour aller dans `config-repo/` : les adresses des bases (`DB_URL`, `DB_USER`),
des autres services (`ASSUJETTIS_URL`, `DECLARATION_URL`), du broker et de Redis, et les routes de la gateway (ancien
profil Spring `docker` de la gateway, supprimé). `docker-compose.yml` ne passe plus aux services que leurs secrets et
l'adresse de `config-service`.

**Branchement d'un service** (ancre `x-config-client` de `docker-compose.yml`) :

```yaml
SPRING_CONFIG_IMPORT: "configserver:http://config-service:8888"
SPRING_CLOUD_CONFIG_USERNAME: config
SPRING_CLOUD_CONFIG_PASSWORD: "${CONFIG_SERVER_PASSWORD:?...}"
SPRING_CLOUD_CONFIG_FAIL_FAST: "true"     # sans sa configuration, le service refuse de démarrer
```

Sans `SPRING_CONFIG_IMPORT` (tests, lancement local), le service démarre avec son seul `application.yml`
(`spring.cloud.config.import-check.enabled: false`) et ne cherche pas d'annuaire (`eureka.client.enabled: false`,
que `config-repo/application.yml` passe à `true`).

**Modifier un réglage** : modifier le fichier de `config-repo/` (par une PR, relue comme du code), puis redémarrer le
service concerné (`docker compose restart declaration-service`). `config-service` relit les fichiers à chaque
demande : il n'a pas besoin de redémarrer.

## Aucun secret versionné

`config-repo/` ne contient **aucun** mot de passe, clé ou jeton. Un secret n'y apparaît que sous la forme d'une
variable sans valeur par défaut, par exemple l'adresse de l'annuaire :

```yaml
defaultZone: http://eureka:${EUREKA_PASSWORD}@discovery-service:8761/eureka/
```

`config-service` sert ce texte **tel quel** : c'est chaque service qui remplace `${EUREKA_PASSWORD}` par la valeur de
sa propre variable d'environnement (fichier `.env`, jamais versionné). Le serveur de configuration ne connaît donc
aucun secret et ne peut pas en divulguer. Les mots de passe des bases (`DB_PASSWORD`), les clés de chiffrement et le
secret JWT restent passés directement aux services par `docker-compose.yml` depuis `.env`.

S31 : le compte de service des appels internes suit la même règle. `config-repo/assujettis-service.yml`,
`declaration-service.yml` et `workflow-service.yml` activent `/interne/**` avec
`dop.interne.comptes.reconciliation-service.password: ${RECONCILIATION_SERVICE_PASSWORD}`, et
`config-repo/reconciliation-service.yml` donne les adresses des services appelés ; la valeur vient du `.env` de
chacun des services concernés (ancre `x-compte-rapprochement` de `docker-compose.yml`). Voir `rapprochement.md`.
S34 : `scoring-service` (Python, sans config-service) reçoit le même mot de passe par la même ancre, et
`config-repo/reconciliation-service.yml` ajoute son adresse (`scoring-url`). Voir `score-risque.md`.

Vérifications automatiques :

| Où | Quoi |
|---|---|
| `ConfigRepoSansSecretTests` (config-service, CI) | chaque propriété dont le nom désigne un secret (`password`, `secret`, `token`, `...-key`, `keystore`...) et chaque mot de passe placé dans une adresse vaut `${VARIABLE}` sans valeur par défaut ; chaque variable utilisée est déclarée dans `.env.example` |
| `ConfigServiceTests` | les `${VARIABLES}` sont servies non résolues ; une valeur présente dans l'environnement du serveur n'apparaît jamais dans la configuration servie ; sans mot de passe : 401 |
| `ClientDeConfigurationTests` | un service démarré comme dans docker compose reçoit `config-repo/` (prioritaire sur son `application.yml`) et résout lui-même les variables ; avec un mauvais mot de passe, il refuse de démarrer |
| gitleaks (CI, à chaque push) | aucun secret dans le dépôt ni son historique |
| DAST (CI, stack démarrée) | aucune valeur secrète du `.env` (générées aléatoirement pour la CI) dans la configuration servie aux 10 services ; `DB_URL` absent de l'environnement des services, pourtant connectés à leur base |

`config-service` et `discovery-service` sont protégés par HTTP Basic (comptes `config` et `eureka`, mots de passe
`CONFIG_SERVER_PASSWORD` et `EUREKA_PASSWORD` dans `.env`) : un conteneur compromis sur `dop-net` ne peut ni lire la
configuration ni inscrire une fausse instance pour détourner une route. Seule leur santé (`/actuator/health`) reste
ouverte, pour le healthcheck de Docker.

## Annuaire des services : `discovery-service`

**Inscription** : chaque service Java s'inscrit au démarrage sous son nom (`spring.application.name`), avec pour
adresse ce même nom, qui est son nom DNS sur `dop-net` : l'adresse reste valable quand Docker relance le conteneur
avec une autre adresse IP (S58). Le service renouvelle son bail toutes les 10 s ; sans renouvellement pendant 30 s
(arrêt brutal), l'annuaire le retire. Un arrêt propre (`docker stop`) le retire aussitôt.

`scoring-service` (Python) s'inscrit de la même façon par l'API REST d'Eureka (`scoring-service/app/annuaire.py`,
bibliothèque standard seulement) : inscription au démarrage, renouvellement toutes les 10 s, nouvelle inscription si
l'annuaire a oublié le bail, retrait à l'arrêt.

**Routage** : les routes de la gateway désignent les services par leur nom (`uri: lb://declaration-service`), sans
adresse ni port. La gateway lit l'annuaire toutes les 5 s et garde la liste des instances 5 s. Un service absent de
l'annuaire répond **503** avec `Retry-After: 10`, comme un service injoignable (S58).

Le tableau de bord d'Eureka liste les instances inscrites. Il n'est joignable que depuis `dop-net`, par exemple :

```bash
docker compose exec discovery-service sh -c \
  'curl -s -u "eureka:$EUREKA_PASSWORD" -H "Accept: application/json" http://localhost:8761/eureka/apps'
```

**Réglages de l'annuaire** (`discovery-service/src/main/resources/application.yml`), adaptés à une plateforme d'un
exemplaire par service :

| Réglage | Valeur | Pourquoi |
|---|---|---|
| auto-préservation | désactivée | une instance arrêtée brutalement est retirée au lieu d'être gardée (prévu pour les pannes réseau des grands parcs) |
| retrait des baux expirés | toutes les 5 s | |
| cache des réponses | 3 s (30 s par défaut) | inscriptions et retraits visibles de la gateway en quelques secondes |
| annuaire redémarré | lectures refusées pendant 15 s | la gateway garde le dernier registre lu le temps que les services se réinscrivent, au lieu de lire un annuaire vide |

## Démarrage et pannes

- **Démarrage** : `config-service` et `discovery-service` démarrent avec PostgreSQL et RabbitMQ ; les services Java
  et la gateway attendent qu'ils soient sains (`depends_on`, ancre `x-plateforme-prete`).
- **`config-service` arrêté** : les services démarrés continuent (configuration lue au démarrage). Un service qui
  redémarre pendant ce temps refuse de démarrer sans sa configuration ; Docker le relance jusqu'au retour de
  `config-service`.
- **`discovery-service` arrêté** : la gateway garde le dernier registre lu et continue de router ; les services
  retentent de renouveler leur bail. À son retour, chaque service se réinscrit à son renouvellement suivant (10 s au
  plus), pendant que l'annuaire refuse les lectures (15 s).

Mesuré en local (les jars lancés comme dans docker compose) : pendant 20 s d'arrêt de l'annuaire puis 50 s après son
redémarrage, 276 requêtes via la gateway vers trois services, **aucune en échec** ; sans le délai de 15 s, la gateway
lisait un annuaire vide et répondait 503 pendant 5 s. Le scénario est rejoué à chaque exécution de la DAST
(`scripts/test-resilience.sh`, scénario 7, voir [resilience.md](resilience.md)).

## Limites du démonstrateur et production

- Dépôt de configuration : un dossier du dépôt de code (backend `native`). En production, un dépôt Git dédié
  (`spring.cloud.config.server.git.uri`), avec ses propres droits de relecture ; le réseau des services n'a pas accès
  à Internet ici (S57).
- Secrets : variables d'environnement issues de `.env`. En production, un coffre (Vault, via Spring Cloud Vault, ou
  les secrets de l'orchestrateur), voir [secrets-management.md](secrets-management.md).
- Spring Cloud Config 4.3.4 : la CVE-2026-47894 (moyenne) permet à un client **authentifié** du backend `native` de
  lire des fichiers hors de `config-repo/` ; le correctif open source n'existe qu'en 5.0.5 (Spring Boot 4). Atténuation :
  compte `config` exigé, serveur joignable seulement sur `dop-net`, conteneur non root sans autre secret que ce mot de
  passe. Détails et exceptions datées : [securite.md](securite.md).
- Un seul annuaire et un seul serveur de configuration : sans redondance. Eureka sait répliquer entre plusieurs
  annuaires (`eureka.client.service-url.defaultZone` listant les pairs).
- Sur Kubernetes, l'annuaire et la configuration seraient ceux de la plateforme (Services et DNS, ConfigMaps et
  Secrets) ; `discovery-service` et `config-service` deviendraient inutiles.
