# Cycle de contrôle des déclarations (workflow-service)

Démonstrateur académique : données de test uniquement.

## Dossier de suivi (S25)

Chaque déclaration déposée ouvre **automatiquement** un dossier de suivi :

1. declaration-service annonce le dépôt (`declaration.soumise`, voir `docs/evenements.md`) avec la juridiction compétente de l'agent (`ressort`), lue sur sa liste validée par l'autorité de tutelle (S70).
2. workflow-service consomme l'annonce (file `dop.workflow.dossiers`) et ouvre le dossier au statut **Ouvert**, affecté à cette juridiction : la Cour des comptes ou une Cour régionale des comptes.
3. Un seul dossier par déclaration : une annonce reçue deux fois est sans effet. Une annonce sans ressort valide part en DLQ.

Le dossier ne contient que les références du dépôt (numéro, type, année, déclarant, catégorie, ressort). Le contenu de la déclaration reste dans declaration-service.

Le dépôt est aussi rapproché des données de la DGI, de l'ANCFCC et de la NARSA par reconciliation-service (S31) : le résultat est rattaché au dossier, les magistrats du ressort sont prévenus des écarts (S32) et les qualifient, faux positif ou confirmé (S33). Voir `docs/rapprochement.md`. Il arrive avec le score de risque de la déclaration (S34), qui permet de trier les dossiers (S35) et s'explique par ses facteurs principaux (S36) : voir `docs/score-risque.md`.

## Statuts

| Statut | Libellé | Atteint par | Actions possibles ensuite |
|---|---|---|---|
| `OUVERT` | Ouvert | réception du dépôt (S25) | examen |
| `EN_EXAMEN` | En examen | `POST /dossiers/{id}/examen` (S26) | observation, clôture |
| `OBSERVATION_EMISE` | Observation émise, en attente de réponse | `POST /dossiers/{id}/observations` (S27) | réponse du déclarant (pas de clôture ni de seconde observation en attendant) |
| `REPONSE_RECUE` | Réponse reçue | réponse du déclarant (S28), ou régularisation après une mise en demeure | nouvelle observation, clôture |
| `MISE_EN_DEMEURE` | Mise en demeure | contrôle quotidien des délais, échéance passée sans réponse (S29) | régularisation par le déclarant, ou transmission au parquet une fois le délai de régularisation écoulé |
| `TRANSMIS_PARQUET` | Transmis au parquet | `POST /dossiers/{id}/transmission-parquet` (S72) | **aucune** : statut définitif (409) |
| `CLOTURE` | Clôturé | `POST /dossiers/{id}/cloture` (S30) | **aucune** : le dossier n'est plus modifiable (409) |

## Observations et réponses (S27, S28)

- L'observation déclenche le **délai de réponse** : 60 jours par défaut, modifiable par l'administrateur (S73, `DELAI_REPONSE_OBSERVATION`). L'échéance est une **date**, à l'heure du Maroc : émise le 10/12/2026, réponse attendue au plus tard le 08/02/2027. Le délai appliqué est conservé sur l'observation.
- L'annonce `dossier.observation.emise` (table d'envoi, même transaction) permet de prévenir le déclarant (S71). Elle ne contient ni le texte de l'observation ni l'identité du magistrat.
- La réponse du déclarant est **horodatée**. Après l'échéance, elle reste acceptée mais est marquée `horsDelai`. Une observation ne reçoit qu'une réponse.
- Observations et réponses sont chiffrées au repos (4000 caractères maximum chacune).

## Mise en demeure (S29) et transmission au parquet (S72)

- Une **tâche planifiée** contrôle les délais chaque jour à 2 h, heure du Maroc (`dop.workflow.controle-delais.cron`, `-` pour la désactiver). Toute observation restée sans réponse **après** son échéance vaut mise en demeure : le jour de l'échéance, le déclarant est encore dans le délai.
- Le dossier passe **Mise en demeure** (acteur `systeme` dans l'historique) et un **délai de régularisation** court : 60 jours par défaut, modifiable par l'administrateur (S73, `DELAI_REGULARISATION`). Exemple : échéance le 08/02/2027, mise en demeure le 09/02/2027, régularisation attendue au plus tard le 10/04/2027.
- L'annonce `dossier.mise-en-demeure` (table d'envoi, même transaction) permet de prévenir le déclarant (S71). Comme pour l'observation, elle ne contient que des références et des dates. La mise en demeure est aussi tracée dans le journal d'audit (action `MISE_EN_DEMEURE`, acteur `systeme`).
- Le contrôle est **idempotent** : un dossier n'est mis en demeure qu'une fois, et un contrôle manqué (service arrêté à 2 h) est rattrapé le lendemain. Chaque dossier est traité dans sa propre transaction ; si le déclarant répond au même moment, sa réponse l'emporte.
- **Régularisation** : le déclarant répond à l'observation depuis son espace, comme en S28. Le dossier repasse « Réponse reçue » et l'historique indique si la régularisation est arrivée dans le délai de la mise en demeure. Une réponse tardive reste acceptée tant que le dossier n'est pas transmis au parquet.
- **Transmission au parquet** : possible seulement pour un dossier **mis en demeure, sans régularisation**, à partir du lendemain de la date limite de régularisation (sinon 409 avec la date). Le magistrat donne un motif (chiffré au repos). Le statut est définitif, l'étape est historisée et l'accès est tracé dans l'audit (action `TRANSMISSION_PARQUET`).
- Pendant la mise en demeure, le magistrat ne peut ni émettre une autre observation, ni clôturer le dossier (409).

## Rappels avant échéance (S37)

Une tâche planifiée (chaque jour à 8 h, heure du Maroc ; `dop.workflow.rappels.cron`, `-` pour la désactiver) prévient le déclarant **15 jours avant** l'échéance (`DELAI_RAPPEL_ECHEANCE`, 1 à 60 jours, modifiable par l'administrateur) :

- d'une observation encore **sans réponse** : rappel avant l'échéance de réponse (exemple : observation émise le 10/12/2026, échéance le 08/02/2027, rappel le 24/01/2027) ;
- d'une **mise en demeure non régularisée** : rappel avant la fin du délai de régularisation (exemple : régularisation attendue au plus tard le 10/04/2027, rappel le 26/03/2027).

Un seul rappel de chaque sorte par observation, par l'annonce `echeance.rappel` (notification et courriel, voir [evenements.md](evenements.md)), tracé dans le journal d'audit (action `RAPPEL_ECHEANCE`, acteur `systeme`). Le rappel ne change ni le statut ni l'historique du dossier. Un rappel manqué est rattrapé jusqu'au jour de l'échéance inclus.

Le délai de réponse de 60 jours vient du backlog (S28, S29). Le backlog ne fixe pas le délai de régularisation après la mise en demeure : il vaut 60 jours par défaut, comme le délai de réponse, et reste **à confirmer**. Le rapport de la Cour des comptes sur ses activités non juridictionnelles cite des mises en demeure sans en donner le délai. L'administrateur modifie ces deux délais sans redéployer (S73, voir `docs/parametres-legaux.md`).

Chaque changement de statut est **historisé** : ancien et nouveau statut, auteur (e-mail du magistrat, ou `systeme`), date.

## API (magistrats, via la gateway : `/workflow/...`)

| Méthode | Chemin | Rôle |
|---|---|---|
| GET | `/dossiers?statut=&tri=&page=&taille=` | dossiers du ressort, du plus récent au plus ancien (`tri=depot`, par défaut) ou par score de risque décroissant, sans score à la fin (`tri=risque`, S35) ; `taille` de 1 à 100 ; chaque ligne porte `ecartsAExaminer`, `scoreRisque` et `niveauRisque` |
| GET | `/dossiers/{id}` | détail du dossier |
| GET | `/dossiers/{id}/historique` | changements de statut, rapprochement reçu et qualification des écarts |
| POST | `/dossiers/{id}/examen` | ouvre l'examen : statut « En examen » |
| POST | `/dossiers/{id}/observations` | observation, corps `{"texte": "..."}` (3 à 4000 caractères) |
| POST | `/dossiers/{id}/cloture` | clôture, corps `{"motif": "..."}` (3 à 1000 caractères) |
| POST | `/dossiers/{id}/transmission-parquet` | transmission au parquet, corps `{"motif": "..."}` (3 à 1000 caractères) |
| GET | `/dossiers/{id}/rapprochement` | rapprochement avec les administrations : sources, écarts et décisions (S31, S32), score de risque et ses facteurs principaux (`risque`, S34, S36) |
| POST | `/dossiers/{id}/ecarts/{ecartId}/decision` | qualification d'un écart, corps `{"decision": "FAUX_POSITIF" ou "CONFIRME", "motif": "..."}` (3 à 1000 caractères), après l'ouverture de l'examen (S33) |

Le détail d'un dossier contient ses observations, avec les réponses, la date de mise en demeure et la date limite de régularisation (`miseEnDemeureLe`, `echeanceRegularisation`).

## API (déclarants : leurs propres dossiers)

| Méthode | Chemin | Rôle |
|---|---|---|
| GET | `/mes-dossiers` | dossiers de suivi de mes déclarations, avec les observations à traiter |
| GET | `/mes-dossiers/{id}` | un de mes dossiers (404 pour celui d'un autre) |
| POST | `/mes-dossiers/{id}/observations/{observationId}/reponse` | réponse, corps `{"texte": "..."}` |

Le déclarant voit la date limite de régularisation après une mise en demeure. Il ne voit ni l'identité des magistrats, ni le motif de clôture ou de transmission au parquet (conclusions internes).

La **vue détaillée de la déclaration** (S26) est servie par declaration-service : `GET /declarations/examen/{declarationId}`. Elle renvoie l'en-tête, le déclarant et toutes les sections (biens immobiliers et mobiliers, revenus, conjoint et enfants). Elle est en lecture seule.

## Contrôle d'accès

- Rôle `MAGISTRAT` obligatoire. Les autres rôles reçoivent 403, et une requête sans jeton 401.
- **Ressort** : le claim `ressort` du JWT (affecté par l'administrateur, `PUT /auth/users/{id}/ressort`) doit être celui du dossier ou de la déclaration. Sinon **404** : l'existence n'est pas révélée. Un magistrat sans ressort reçoit 403 avec un message explicite.
- Le jeton intermédiaire MFA (mot de passe seul) est refusé.
- Déclarant : rôle `DECLARANT` et e-mail du JWT ; le dossier d'une autre personne répond 404.
- Chaque accès est journalisé (S67) : qui, quoi (`CONSULTATION`, `EXAMEN`, `OBSERVATION`, `REPONSE`, `CLOTURE`, `TRANSMISSION_PARQUET`, `DECISION_ECART`...), quand, IP, code de réponse. Les mises en demeure automatiques le sont aussi, avec l'acteur `systeme`.

## Données sensibles

Les motifs de clôture et de transmission au parquet, les observations et les réponses, ainsi que les références et détails des écarts du rapprochement, les motifs de leur qualification et les facteurs du score de risque, sont chiffrés au repos en AES-256-GCM, avec la clé `WORKFLOW_ENCRYPTION_KEY`. En local, ajouter dans `.env` la ligne `WORKFLOW_ENCRYPTION_KEY=` suivie de la valeur générée par `openssl rand -base64 32`. Sans cette clé, le service refuse de démarrer et `docker compose up` s'arrête avec un message explicite.
