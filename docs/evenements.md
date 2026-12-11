# Événements et journal des accès (S62, S67, S39)

## Pourquoi un broker, et pourquoi RabbitMQ

Plusieurs services doivent réagir à ce qui se passe ailleurs sans s'appeler directement : le journal d'audit reçoit chaque accès aux déclarations (S67), le dossier de suivi naît du dépôt d'une déclaration (S25) et les notifications partent après un dépôt ou une observation (S38, S71). Un broker découple ces services. Si l'un d'eux est arrêté, les autres continuent (S58) et les messages l'attendent.

**RabbitMQ** a été préféré à Kafka pour ce démonstrateur :

| Critère | RabbitMQ | Kafka |
|---|---|---|
| Besoin | Messages métier peu nombreux, routage par type | Flux massifs, rejeu d'historique |
| Lettres mortes (DLQ) | Natives (`x-dead-letter-exchange`) | À construire (topics d'erreur) |
| Intégration Spring | `spring-boot-starter-amqp`, `@RabbitListener` | `spring-kafka` |
| Empreinte Docker | Un conteneur d'environ 150 Mo | Broker et contrôleur KRaft, plus lourds |

## Topologie

```
services ──(table d'envoi + relais)──▶ échange topic "dop.evenements"
                                         ├─ "audit.#"             ──▶ file "dop.audit"               ──▶ audit-service
                                         ├─ "declaration.soumise" ──▶ file "dop.document.recepisses" ──▶ document-service (S24)
                                         ├─ "declaration.soumise" ──▶ file "dop.workflow.dossiers"   ──▶ workflow-service (S25)
                                         ├─ "declaration.soumise" ──▶ file "dop.assujettis.depots"   ──▶ assujettis-service (S47)
                                         ├─ "dossier.mise-en-demeure" ──▶ file "dop.assujettis.mises-en-demeure" ──▶ assujettis-service (S74)
                                         ├─ "declaration.soumise" ──▶ file "dop.notification.depots"          ──▶ notification-service (S38)
                                         ├─ "declaration.soumise" ──▶ file "dop.reconciliation.depots" ──▶ reconciliation-service (S31)
                                         ├─ "rapprochement.ecarts-detectes" ──▶ file "dop.notification.ecarts" ──▶ notification-service (S32)
                                         ├─ "dossier.observation.emise" ──▶ file "dop.notification.observations" ──▶ notification-service (S71)
                                         ├─ "dossier.mise-en-demeure" ──▶ file "dop.notification.mises-en-demeure" ──▶ notification-service (S71)
                                         ├─ "compte.reinitialisation.demandee" ──▶ file "dop.notification.reinitialisations" ──▶ notification-service (S68)
                                         └─ "echeance.rappel" ──▶ file "dop.notification.rappels" ──▶ notification-service (S37)
messages refusés ──▶ échange "dop.evenements.dlx" ──▶ files "<file>.dlq" (à examiner)
```

- Les noms sont définis dans `dop-commons` (`TopologieAmqp`), dans `audit-service` (`TopologieAudit`) et dans `reconciliation-service` (`TopologieRapprochement`). **Chaque service qui dépend de `dop-commons` déclare toutes les files** (émetteurs compris), avec les mêmes arguments : aucun message ne se perd si son consommateur démarre après l'émetteur.

| Clé de routage | Émetteur | File (DLQ) | Consommateur |
|---|---|---|---|
| `audit.<service>` | services avec journal des accès | `dop.audit` (`dop.audit.dlq`) | audit-service |
| `declaration.soumise` | declaration-service, au dépôt (S19) | `dop.document.recepisses` (`.dlq`) | document-service : récépissé signé (S24) |
| `declaration.soumise` | declaration-service, au dépôt (S19) | `dop.workflow.dossiers` (`.dlq`) | workflow-service : dossier de suivi affecté au ressort (S25) |
| `declaration.soumise` | declaration-service, au dépôt (S19) | `dop.assujettis.depots` (`.dlq`) | assujettis-service : indicateur de conformité de l'autorité de tutelle (S47) ; seules les références du dépôt sont gardées |
| `declaration.soumise` | declaration-service, au dépôt (S19) | `dop.notification.depots` (`.dlq`) | notification-service : confirmation immédiate au déclarant (S38) |
| `declaration.soumise` | declaration-service, au dépôt (S19) | `dop.reconciliation.depots` (`.dlq`) | reconciliation-service : rapprochement avec la DGI, l'ANCFCC et la NARSA (S31, voir `rapprochement.md`) ; 6 essais si un service appelé est indisponible |
| `rapprochement.ecarts-detectes` | workflow-service, au rattachement d'un rapprochement avec écarts (S32) | `dop.notification.ecarts` (`.dlq`) | notification-service : notification des magistrats du ressort du dossier |
| `dossier.observation.emise` | workflow-service, à l'observation (S27) | `dop.notification.observations` (`.dlq`) | notification-service : notification et courriel au déclarant, avec le délai de réponse (S71) |
| `dossier.mise-en-demeure` | workflow-service, contrôle quotidien des délais (S29) | `dop.assujettis.mises-en-demeure` (`.dlq`) | assujettis-service : tableau de bord de conformité (S74) ; seules les références sont gardées |
| `dossier.mise-en-demeure` | workflow-service, contrôle quotidien des délais (S29) | `dop.notification.mises-en-demeure` (`.dlq`) | notification-service : notification et courriel au déclarant, avec le délai de régularisation (S71) |
| `compte.reinitialisation.demandee` | auth-service, mot de passe oublié (S68) | `dop.notification.reinitialisations` (`.dlq`) | notification-service : courriel avec le lien de réinitialisation, sans notification dans l'application |
| `echeance.rappel` | assujettis-service, declaration-service et workflow-service, rappel quotidien (S37) | `dop.notification.rappels` (`.dlq`) | notification-service : rappel au déclarant N jours avant une échéance (notification et courriel) |
- Le broker n'est joignable que sur le réseau interne `dop-net` : aucun port n'est publié. Ses identifiants viennent de `.env` (`RABBITMQ_USER`, `RABBITMQ_PASSWORD`), et la CI en tire de nouveaux au hasard à chaque exécution.

## Envoi fiable : table d'envoi (outbox) et relais

1. Un service n'envoie jamais directement au broker. `PublicateurEvenements.publier(clé, contenu)` écrit l'événement dans sa table `evenements_sortants`. Dans une transaction métier, l'événement est validé ou annulé avec elle.
2. `RelaisEvenements` lit cette table chaque seconde. Il publie dans l'ordre et attend l'**accusé de réception** du broker (publisher confirms) avant de supprimer la ligne.
3. Si le broker est arrêté, l'envoi s'interrompt et reprend au passage suivant, **sans perte**. Le service reste `UP` : la santé RabbitMQ n'entre pas dans `/actuator/health`.
4. Un message peut partir deux fois, par exemple si un accusé est perdu. Chaque message porte un identifiant unique (`messageId`) ; audit-service écarte les doublons et document-service ne crée qu'un récépissé par dépôt.

Côté consommateur, un message illisible ou invalide est refusé sans remise en file et part en **DLQ**. Une erreur passagère est réessayée 3 fois, avec une attente de 1 s puis 2 s, avant la DLQ.

Pour examiner les files et leurs DLQ en local : `docker exec dop-rabbitmq rabbitmqctl list_queues name messages consumers`. La CI (DAST) vérifie que chaque file a son consommateur et que toutes les DLQ sont vides.

## Journal des accès (S67, S39)

Dans chaque service métier, le filtre `JournalAccesFilter` de `dop-commons` enregistre **chaque requête** sur les chemins listés par `dop.journal.chemins` (declaration-service : `/declarations/**`). Il couvre les consultations, les créations, les modifications, les suppressions et les dépôts, **y compris les accès refusés** (403, 404...).

| Champ | Exemple | Sens |
|---|---|---|
| `actor`, `actorRole` | `sara@test.ma`, `DECLARANT` | qui (lu dans le JWT, jamais dans la requête) |
| `action` | `CONSULTATION`, `CREATION`, `MODIFICATION`, `SUPPRESSION`, `SOUMISSION`, `PARAMETRE_LEGAL`... | quoi |
| `resource`, `details` | `/declarations/42`, `GET /declarations/{id}` | sur quoi (identifiants techniques uniquement) |
| `occurredAt` | `2026-12-10T09:15:30.123Z` | quand |
| `sourceIp` | `203.0.113.7` | d'où |
| `outcome` | `200`, `403` | résultat (code HTTP) |

**Aucun contenu métier** n'est transmis : ni corps de requête, ni réponse, ni paramètres. Un contrôleur peut compléter `details` avec des valeurs non personnelles (attribut de requête `JournalAccesFilter.ATTRIBUT_DETAILS`) : c'est le cas d'un délai légal modifié (S73), journalisé avec l'ancienne et la nouvelle valeur. L'administrateur consulte le journal via `GET /audit/events` (filtres `actor` et `action`). Chaque entrée, contexte compris, est scellée dans la chaîne de hachages (`GET /audit/events/verify`).

### Adresse IP d'origine

- nginx (frontend) pose `X-Real-IP` avec l'adresse du navigateur.
- La gateway calcule l'IP du client (`ClientIpFilter`) et la transmet dans `X-Real-IP`, en **remplaçant** toute valeur envoyée par le client. Elle ne croit l'en-tête de nginx que si la connexion vient d'un proxy de confiance : `dop.gateway.proxies-de-confiance`, par défaut les réseaux privés, donc le réseau Docker. Le rate limiting compte désormais par navigateur, et non plus par conteneur nginx.
- Les services appliquent la même règle (`dop.journal.proxies-de-confiance`).
- Limite du démonstrateur : un client sur la machine hôte passe par l'adresse privée du pont Docker et pourrait donc annoncer une autre IP. En production, il faut n'exposer qu'un seul point d'entrée et restreindre ces propriétés à l'adresse du reverse proxy.

## Contrat JSON d'un dépôt (clé `declaration.soumise`)

Écrit dans la table d'envoi **dans la transaction du dépôt** : un dépôt refusé n'est jamais annoncé.

```json
{"declarationId": 43, "numeroDepot": "DOP-2026-000043", "declarantEmail": "sara@test.ma",
 "type": "RENOUVELLEMENT", "anneeReference": 2026, "soumiseLe": "2026-12-10T09:59:58Z",
 "categorieAssujetti": "FONCTIONNAIRE_ETAT", "ressort": "CRC_RABAT"}
```

Aucun contenu métier (biens, revenus, bénéficiaires) : seulement les références du dépôt, la catégorie de l'agent (S69) et la juridiction compétente (`ressort`, S25), lues sur sa liste validée (S70). Un message invalide part en DLQ ; un message reçu deux fois est sans effet (un seul récépissé et un seul dossier de suivi par dépôt). Pour workflow-service, un `ressort` absent ou inconnu rend le message invalide : le dossier ne serait affecté à aucune juridiction.

Les consommateurs lisent les annonces avec `LecteurAnnonces` (dop-commons) : JSON vers record, contrôle des contraintes, refus sans remise en file (donc DLQ) si l'annonce est illisible ou invalide.

## Contrat JSON d'une entrée de journal (clé `audit.<service>`)

```json
{"service":"declaration-service","actor":"sara@test.ma","actorRole":"DECLARANT","action":"CONSULTATION",
 "resource":"/declarations/42","outcome":"200","sourceIp":"203.0.113.7",
 "occurredAt":"2026-12-10T09:15:30.123Z","details":"GET /declarations/{id}"}
```

Propriétés AMQP : `messageId` (UUID, dédoublonnage), `appId` (service émetteur), `content_type=application/json`, livraison persistante.

Une action menée par le service lui-même, sans requête HTTP, est journalisée avec `MessageAudit.systeme(...)` : acteur `systeme`, sans rôle ni IP, résultat `SUCCES`. Exemple, la mise en demeure automatique (S29) :

```json
{"service":"workflow-service","actor":"systeme","actorRole":null,"action":"MISE_EN_DEMEURE",
 "resource":"/dossiers/7","outcome":"SUCCES","sourceIp":null,
 "occurredAt":"2027-02-09T01:00:00Z","details":"observation=3"}
```

## Contrat JSON d'écarts détectés (clé `rapprochement.ecarts-detectes`, S32)

Les références du dossier et le nombre d'écarts, jamais leur contenu (ni CIN, ni bien, ni montant) :

```json
{"dossierId": 7, "declarationId": 43, "numeroDepot": "DOP-2026-000043", "ressort": "CRC_RABAT",
 "nombreEcarts": 2, "detectesLe": "2026-12-11T09:00:05Z"}
```

## Contrat JSON d'une mise en demeure (clé `dossier.mise-en-demeure`)

```json
{"dossierId": 7, "declarationId": 43, "numeroDepot": "DOP-2026-000043", "declarantEmail": "sara@test.ma",
 "observationId": 3, "echeanceObservation": "2027-02-08", "miseEnDemeureLe": "2027-02-09T01:00:00Z",
 "echeanceRegularisation": "2027-04-10"}
```

Écrit dans la table d'envoi dans la transaction de la mise en demeure. Comme `dossier.observation.emise`, il ne contient ni le texte de l'observation ni l'identité du magistrat : le déclarant les lit dans son espace.

## Contrat JSON d'un rappel d'échéance (clé `echeance.rappel`)

```json
{"reference": "observation:3", "nature": "REPONSE_OBSERVATION", "destinataire": "sara@test.ma",
 "echeance": "2027-02-08", "declarationId": 43, "numeroDepot": "DOP-2026-000043",
 "emisLe": "2027-01-24T07:00:00Z"}
```

Contrat commun aux trois émetteurs (`RappelEcheance` dans `dop-commons`). Chaque émetteur lance une tâche planifiée chaque jour à 8 h (heure du Maroc ; `dop.<service>.rappels.cron`, `-` la désactive). Elle prévient le déclarant une seule fois par échéance, N jours avant (`DELAI_RAPPEL_ECHEANCE`, 15 par défaut, voir [paramètres légaux](parametres-legaux.md)).

| `nature` | Émetteur | Échéance | Rappel si | `reference` |
|---|---|---|---|---|
| `DECLARATION_INITIALE` | assujettis-service | entrée en fonction + délai légal (S13) | agent d'une liste validée (S70), aucun dépôt depuis son entrée en fonction (S47) | `declaration-initiale:<assujetti>:<échéance>` |
| `DECLARATION_CESSATION` | declaration-service | date de cessation + délai légal (S66) | déclaration de cessation encore en brouillon | `cessation:<déclaration>:<échéance>` |
| `REPONSE_OBSERVATION` | workflow-service | réponse à une observation (S27) | observation sans réponse, dossier en attente de réponse | `observation:<observation>` |
| `REGULARISATION` | workflow-service | fin du délai de régularisation (S29) | mise en demeure non régularisée | `regularisation:<observation>` |

- Une seule fois par échéance : l'émetteur note le rappel par une **mise à jour conditionnelle** de la ligne (colonnes `rappel_echeance`, `rappel_reponse_le`, `rappel_regularisation_le`), dans la transaction qui écrit l'annonce. Deux exemplaires du service ne peuvent donc pas l'envoyer tous les deux. Cette mise à jour revérifie aussi les conditions du rappel (brouillon toujours non déposé, observation toujours sans réponse, statut du dossier) : un déclarant qui agit pendant la tâche n'est pas rappelé. Elle ne touche ni la version d'un brouillon (verrou optimiste), ni le statut d'un dossier.
- Chaque échéance est traitée dans sa propre transaction (`EnvoiRappels` dans `dop-commons`, commun aux trois émetteurs) : un rappel en échec est annulé avec sa mise à jour conditionnelle, il ne bloque pas les autres et il est retenté au passage suivant.
- Une échéance recalculée (fiche d'agent réimportée avec une autre date, date de cessation corrigée) change la référence : elle appelle un nouveau rappel.
- Un passage manqué (service arrêté à 8 h) est rattrapé au suivant, jusqu'au jour de l'échéance inclus. Une échéance passée ne donne plus de rappel : l'agent apparaît alors comme défaillant (S47, S74) ou, pour une observation, il est mis en demeure (S29).
- Chaque rappel est tracé dans l'audit : action `RAPPEL_ECHEANCE`, acteur `systeme`.
- Pas de rappel pour le renouvellement : l'indicateur de conformité (S47) ne suit que la déclaration initiale.

## Ajouter le journal à un autre service

1. Dépendance Maven `ma.ensa.dop:dop-commons`.
2. `dop.journal.chemins: /mon-chemin/**` dans `application.yml`.
3. Dans `docker-compose.yml`, ajouter `<<: *rabbitmq-client` aux variables d'environnement du service.
4. Dans les tests sans broker, ajouter `dop.evenements.relais.actif=false` : les tests vérifient la table d'envoi.

## Notifications (S38, S71, S49, S37)

notification-service crée une notification par annonce, dans le **centre de notifications** du destinataire, et la
double d'un courriel. Une annonce reçue deux fois ne crée qu'une notification (clé métier : `depot:<id>`,
`observation:<id>`, `mise-en-demeure:<id>`, `rappel:<reference>`, `ecarts:<dossierId>`).

| Annonce | Notification | Contenu |
|---|---|---|
| `declaration.soumise` | Déclaration déposée (S38) | numéro de dépôt, date et heure ; lien vers la déclaration |
| `dossier.observation.emise` | Observation sur votre déclaration (S71) | délai de réponse en jours et échéance ; jamais le texte de l'observation |
| `dossier.mise-en-demeure` | Mise en demeure (S71) | échéance manquée, délai de régularisation en jours (60 par défaut) et nouvelle échéance |
| `echeance.rappel` | Rappel : déclaration à déposer, observation en attente de réponse ou mise en demeure à régulariser (S37) | échéance et jours restants, comptés depuis le rappel ; lien vers les déclarations, le brouillon de cessation ou l'espace déclarant |
| `rapprochement.ecarts-detectes` | Écarts détectés sur un dossier (S32) | numéro de dépôt, nombre d'écarts et date ; lien vers le dossier. Destinée au ressort : chaque magistrat de ce ressort en reçoit sa copie à sa première lecture et la marque lue pour lui seul ; pas de courriel |

- API (via la gateway, préfixe `/notification`) : `GET /mes-notifications?limite=50`, `GET /mes-notifications/non-lues`,
  `POST /mes-notifications/{id}/lue`, `POST /mes-notifications/lues`. Le destinataire est lu dans le JWT ; la
  notification d'un autre utilisateur répond 404.
- Courriels : **désactivés par défaut** dans le démonstrateur, l'envoi est seulement journalisé avec une adresse masquée
  (`s***@test.ma`). Pour les envoyer vers un serveur SMTP de test : `SMTP_ACTIF=true` et `SMTP_HOST` dans `.env`. Un
  échec SMTP n'empêche jamais la notification dans l'application.
