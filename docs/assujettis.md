# Liste des assujettis (S11, S12, S13, S69, S70)

L'autorité de tutelle tient la liste nominative des agents soumis à la déclaration obligatoire du patrimoine.
Toutes les données d'exemple sont fictives (démonstrateur académique).

## Format du fichier CSV (S11, S69)

En-tête obligatoire, séparateur `,` ou `;` (détecté), encodage UTF-8 (le BOM d'Excel est accepté).
Exemple complet : [`docs/exemples/assujettis.csv`](exemples/assujettis.csv).

| Colonne | Règle |
|---|---|
| `cin` | 1 ou 2 lettres puis 5 ou 6 chiffres (`AB123456`) ; identifiant de l'agent (un nouvel import met la fiche à jour) |
| `nom`, `prenom`, `fonction`, `organisme` | obligatoires, sans `= + - @` en début de champ (injection de formule) |
| `email` | adresse du compte de l'agent : sert au rapprochement (S12) |
| `date_entree_fonction` | `2026-03-15` ou `15/03/2026`, pas dans le futur ; calcule les échéances (S13) |
| `categorie` | **obligatoire (S69)**, un code ci-dessous, casse indifférente |
| `ressort` | **obligatoire** : juridiction compétente pour l'agent (S25), un code ci-dessous |

Règle « tout ou rien » : une seule ligne invalide et rien n'est importé ; la réponse (422) donne, pour chaque erreur, la ligne, la colonne et le message (pour un code inconnu : la liste des valeurs acceptées).

### Catégories (S69, FR-07)

| Code | Libellé |
|---|---|
| `FONCTIONNAIRE_ETAT` | Fonctionnaire ou agent de l'État |
| `AGENT_COLLECTIVITE_TERRITORIALE` | Agent d'une collectivité territoriale |
| `AGENT_ETABLISSEMENT_PUBLIC` | Agent d'un établissement ou d'une entreprise publics |
| `ELU_COLLECTIVITE_TERRITORIALE` | Élu d'un conseil de collectivité territoriale |
| `ELU_CHAMBRE_PROFESSIONNELLE` | Élu d'une chambre professionnelle |

Les populations reprennent celles que vise la Cour des comptes dans ses campagnes de déclaration (agents publics et élus des collectivités territoriales et des chambres professionnelles). La liste exacte de l'article 2 de la loi 54-06 reste à confirmer avec l'enseignant.

### Juridictions (`ressort`)

`COUR_DES_COMPTES`, `CRC_RABAT`, `CRC_CASABLANCA`, `CRC_FES`, `CRC_MARRAKECH` : mêmes codes que le ressort des magistrats (auth-service). Le dossier de suivi d'une déclaration est affecté à cette juridiction (S25) et seuls ses magistrats le voient (S46, S54).

`GET /assujettis/referentiels` renvoie ces deux listes (codes et libellés) pour les listes déroulantes du frontend.

## Catégorie modifiable et filtre (S69)

- `GET /assujettis?categorie=ELU_CHAMBRE_PROFESSIONNELLE` : liste filtrée.
- `PATCH /assujettis/{id}/categorie` `{"categorie": "..."}` : changement par l'autorité de tutelle ; la fiche garde la date et l'auteur du dernier changement (`categorieModifieeLe`, `categorieModifieePar`), et le journal des accès (S67) trace l'opération.

## Validation de la liste (S70, art. 6, RG-01)

1. Chaque import (fichier ou formulaire) crée une **liste en brouillon** (`statut: BROUILLON`).
2. L'autorité de tutelle la contrôle puis la **valide** : `POST /assujettis/imports/{id}/validation`. La date et l'auteur sont conservés (`valideeLe`, `valideePar`) ; une liste validée ne peut pas l'être une seconde fois (409). L'action est tracée dans le journal des accès sous `VALIDATION`.
3. **Seuls les agents d'une liste validée peuvent déposer** : avant chaque dépôt, declaration-service interroge `GET /assujettis/me/verification` avec le jeton de l'agent.
   - agent absent de la liste : dépôt refusé (403) ;
   - agent présent mais liste non validée : il peut préparer son brouillon, le dépôt est refusé (409) jusqu'à la validation ;
   - assujettis-service indisponible : dépôt refusé (503), jamais accepté sans vérification.
4. Une fiche mise à jour par un nouvel import repasse par la validation : c'est la liste qui a enregistré sa version actuelle qui compte (`statutListe` dans `GET /assujettis`).

Au dépôt, la catégorie et la juridiction de l'agent sont figées sur la déclaration (`categorieAssujetti`, `ressort`) et annoncées dans l'événement `declaration.soumise` (voir [evenements.md](evenements.md)).

## Rappel avant l'échéance de la déclaration initiale (S37)

Chaque jour à 8 h (heure du Maroc ; `dop.assujettis.rappels.cron`, `-` pour la désactiver), assujettis-service prévient l'agent **15 jours avant** l'échéance de sa déclaration initiale (`DELAI_RAPPEL_ECHEANCE`, 1 à 60 jours, modifiable par l'administrateur), une seule fois par échéance, s'il figure sur une **liste validée** et n'a encore **rien déposé** depuis son entrée en fonction. Le rappel part par l'annonce `echeance.rappel` (notification et courriel, voir [evenements.md](evenements.md)) et il est tracé dans le journal d'audit (action `RAPPEL_ECHEANCE`). Une fiche réimportée avec une autre date d'entrée en fonction donne une nouvelle échéance, donc un nouveau rappel. Les déclarations de cessation encore en brouillon sont rappelées de la même façon par declaration-service.

## Tableau de bord de conformité (S74, FR-39)

`GET /assujettis/tableau-de-bord` (écran « Tableau de bord ») renvoie uniquement des nombres, sans donnée nominative :

| Indicateur | Définition |
|---|---|
| Taux de dépôt | assujettis en règle (une déclaration déposée depuis l'entrée en fonction) / assujettis du périmètre, en % arrondi |
| Déclarations | déclarations déposées par les assujettis du périmètre, renouvellements compris (événement `declaration.soumise`) |
| Défaillants | assujettis sans dépôt après leur échéance (`EN_RETARD` de S47) |
| Mises en demeure | mises en demeure adressées aux assujettis du périmètre (événement `dossier.mise-en-demeure`, file `dop.assujettis.mises-en-demeure`) |

Chaque indicateur est donné pour l'ensemble et pour chacune des cinq catégories (une catégorie sans assujetti affiche « — » au lieu d'un taux).

Accès (ABAC) :
- **Autorité de tutelle** : toute la liste.
- **Magistrat** : les assujettis de **son ressort** seulement, lu dans son jeton (`ressort`) ; un magistrat sans ressort reçoit 403.
- Administrateur et déclarant : 403 (S65).
