# Cycle de contrôle des déclarations (workflow-service)

Démonstrateur académique : données de test uniquement.

## Dossier de suivi (S25)

Chaque déclaration déposée ouvre **automatiquement** un dossier de suivi :

1. declaration-service annonce le dépôt (`declaration.soumise`, voir `docs/evenements.md`) avec la juridiction compétente de l'agent (`ressort`), lue sur sa liste validée par l'autorité de tutelle (S70).
2. workflow-service consomme l'annonce (file `dop.workflow.dossiers`) et ouvre le dossier au statut **Ouvert**, affecté à cette juridiction : la Cour des comptes ou une Cour régionale des comptes.
3. Un seul dossier par déclaration : une annonce reçue deux fois est sans effet. Une annonce sans ressort valide part en DLQ.

Le dossier ne contient que les références du dépôt (numéro, type, année, déclarant, catégorie, ressort). Le contenu de la déclaration reste dans declaration-service.

## Statuts

| Statut | Libellé | Atteint par | Actions possibles ensuite |
|---|---|---|---|
| `OUVERT` | Ouvert | réception du dépôt (S25) | examen |
| `EN_EXAMEN` | En examen | `POST /dossiers/{id}/examen` (S26) | observation, clôture |
| `OBSERVATION_EMISE` | Observation émise, en attente de réponse | `POST /dossiers/{id}/observations` (S27) | réponse du déclarant (pas de clôture ni de seconde observation en attendant) |
| `REPONSE_RECUE` | Réponse reçue | réponse du déclarant (S28) | nouvelle observation, clôture |
| `CLOTURE` | Clôturé | `POST /dossiers/{id}/cloture` (S30) | **aucune** : le dossier n'est plus modifiable (409) |

Les mises en demeure (S29) et la transmission au parquet (S72) complèteront ce cycle.

## Observations et réponses (S27, S28)

- L'observation déclenche le **délai de réponse** : 60 jours par défaut (`dop.legal.delai-reponse-jours`, rendu modifiable par S73). L'échéance est une **date**, à l'heure du Maroc : émise le 10/12/2026, réponse attendue au plus tard le 08/02/2027. Le délai appliqué est conservé sur l'observation.
- L'annonce `dossier.observation.emise` (table d'envoi, même transaction) permet de prévenir le déclarant (S71). Elle ne contient ni le texte de l'observation ni l'identité du magistrat.
- La réponse du déclarant est **horodatée**. Après l'échéance, elle reste acceptée mais est marquée `horsDelai`. Une observation ne reçoit qu'une réponse.
- Observations et réponses sont chiffrées au repos (4000 caractères maximum chacune).

Chaque changement de statut est **historisé** : ancien et nouveau statut, auteur (e-mail du magistrat, ou `systeme`), date.

## API (magistrats, via la gateway : `/workflow/...`)

| Méthode | Chemin | Rôle |
|---|---|---|
| GET | `/dossiers?statut=&page=&taille=` | dossiers du ressort, du plus récent au plus ancien (`taille` de 1 à 100) |
| GET | `/dossiers/{id}` | détail du dossier |
| GET | `/dossiers/{id}/historique` | changements de statut |
| POST | `/dossiers/{id}/examen` | ouvre l'examen : statut « En examen » |
| POST | `/dossiers/{id}/observations` | observation, corps `{"texte": "..."}` (3 à 4000 caractères) |
| POST | `/dossiers/{id}/cloture` | clôture, corps `{"motif": "..."}` (3 à 1000 caractères) |

Le détail d'un dossier contient ses observations, avec les réponses.

## API (déclarants : leurs propres dossiers)

| Méthode | Chemin | Rôle |
|---|---|---|
| GET | `/mes-dossiers` | dossiers de suivi de mes déclarations, avec les observations à traiter |
| GET | `/mes-dossiers/{id}` | un de mes dossiers (404 pour celui d'un autre) |
| POST | `/mes-dossiers/{id}/observations/{observationId}/reponse` | réponse, corps `{"texte": "..."}` |

Le déclarant ne voit ni l'identité des magistrats, ni le motif de clôture (conclusion interne).

La **vue détaillée de la déclaration** (S26) est servie par declaration-service : `GET /declarations/examen/{declarationId}`. Elle renvoie l'en-tête, le déclarant et toutes les sections (biens immobiliers et mobiliers, revenus, conjoint et enfants). Elle est en lecture seule.

## Contrôle d'accès

- Rôle `MAGISTRAT` obligatoire. Les autres rôles reçoivent 403, et une requête sans jeton 401.
- **Ressort** : le claim `ressort` du JWT (affecté par l'administrateur, `PUT /auth/users/{id}/ressort`) doit être celui du dossier ou de la déclaration. Sinon **404** : l'existence n'est pas révélée. Un magistrat sans ressort reçoit 403 avec un message explicite.
- Le jeton intermédiaire MFA (mot de passe seul) est refusé.
- Déclarant : rôle `DECLARANT` et e-mail du JWT ; le dossier d'une autre personne répond 404.
- Chaque accès est journalisé (S67) : qui, quoi (`CONSULTATION`, `EXAMEN`, `OBSERVATION`, `REPONSE`, `CLOTURE`...), quand, IP, code de réponse.

## Données sensibles

Le motif de clôture, les observations et les réponses sont chiffrés au repos en AES-256-GCM, avec la clé `WORKFLOW_ENCRYPTION_KEY`. En local, ajouter dans `.env` la ligne `WORKFLOW_ENCRYPTION_KEY=` suivie de la valeur générée par `openssl rand -base64 32`. Sans cette clé, le service refuse de démarrer et `docker compose up` s'arrête avec un message explicite.
