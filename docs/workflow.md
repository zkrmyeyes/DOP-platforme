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
| `EN_EXAMEN` | En examen | `POST /dossiers/{id}/examen` (S26) | clôture |
| `CLOTURE` | Clôturé | `POST /dossiers/{id}/cloture` (S30) | **aucune** : le dossier n'est plus modifiable (409) |

Les observations (S27), réponses (S28), mises en demeure (S29) et la transmission au parquet (S72) complèteront ce cycle.

Chaque changement de statut est **historisé** : ancien et nouveau statut, auteur (e-mail du magistrat, ou `systeme`), date.

## API (magistrats uniquement, via la gateway : `/workflow/...`)

| Méthode | Chemin | Rôle |
|---|---|---|
| GET | `/dossiers?statut=&page=&taille=` | dossiers du ressort, du plus récent au plus ancien (`taille` de 1 à 100) |
| GET | `/dossiers/{id}` | détail du dossier |
| GET | `/dossiers/{id}/historique` | changements de statut |
| POST | `/dossiers/{id}/examen` | ouvre l'examen : statut « En examen » |
| POST | `/dossiers/{id}/cloture` | clôture, corps `{"motif": "..."}` (3 à 1000 caractères) |

La **vue détaillée de la déclaration** (S26) est servie par declaration-service : `GET /declarations/examen/{declarationId}`. Elle renvoie l'en-tête, le déclarant et toutes les sections (biens immobiliers et mobiliers, revenus, conjoint et enfants). Elle est en lecture seule.

## Contrôle d'accès

- Rôle `MAGISTRAT` obligatoire. Les autres rôles reçoivent 403, et une requête sans jeton 401.
- **Ressort** : le claim `ressort` du JWT (affecté par l'administrateur, `PUT /auth/users/{id}/ressort`) doit être celui du dossier ou de la déclaration. Sinon **404** : l'existence n'est pas révélée. Un magistrat sans ressort reçoit 403 avec un message explicite.
- Le jeton intermédiaire MFA (mot de passe seul) est refusé.
- Chaque accès est journalisé (S67) : qui, quoi (`CONSULTATION`, `EXAMEN`, `CLOTURE`...), quand, IP, code de réponse.

## Données sensibles

Le motif de clôture (et, à venir, les observations et les réponses) est chiffré au repos en AES-256-GCM, avec la clé `WORKFLOW_ENCRYPTION_KEY`. En local, ajouter dans `.env` la ligne `WORKFLOW_ENCRYPTION_KEY=` suivie de la valeur générée par `openssl rand -base64 32`. Sans cette clé, le service refuse de démarrer et `docker compose up` s'arrête avec un message explicite.
