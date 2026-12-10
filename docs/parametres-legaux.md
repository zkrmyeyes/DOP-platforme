# Paramètres légaux (S73)

L'administrateur adapte les délais de la loi 54-06 **sans modifier le code ni redéployer**. Chaque service gère les délais qu'il applique, avec le même mécanisme commun (`dop-commons`, paquet `parametres`).

## Délais modifiables

| Code | Service (via la gateway) | Défaut | Bornes | Sert à |
|---|---|---|---|---|
| `DELAI_DECLARATION_INITIALE` | `/assujettis/parametres-legaux` | 3 mois | 0 à 12 mois | échéance de la déclaration initiale après l'entrée en fonction (S13) |
| `DELAI_DEPOT_CESSATION` | `/declarations/parametres-legaux` | 2 mois | 0 à 12 mois | échéance de la déclaration de cessation (S66) |
| `DELAI_REPONSE_OBSERVATION` | `/workflow/parametres-legaux` | 60 jours | 0 à 365 jours | réponse du déclarant à une observation (S27, S28) |
| `DELAI_REGULARISATION` | `/workflow/parametres-legaux` | 60 jours | 0 à 365 jours | régularisation après une mise en demeure, avant le parquet (S29, S72) |
| `DELAI_RAPPEL_ECHEANCE` | `/assujettis/parametres-legaux` | 15 jours | 1 à 60 jours | rappel à l'agent avant l'échéance de sa déclaration initiale (S37) |
| `DELAI_RAPPEL_ECHEANCE` | `/declarations/parametres-legaux` | 15 jours | 1 à 60 jours | rappel au déclarant avant l'échéance de sa cessation encore en brouillon (S37) |
| `DELAI_RAPPEL_ECHEANCE` | `/workflow/parametres-legaux` | 15 jours | 1 à 60 jours | rappel au déclarant avant l'échéance de sa réponse ou de sa régularisation (S37) |

- Les valeurs par défaut sont celles du backlog (3 mois, 60 jours, 2 mois). Elles se règlent aussi dans `application.yml` (`dop.legal.*`). Le délai de régularisation n'est pas fixé par le backlog : 60 jours, **à confirmer**.
- Une modification s'applique **aux décisions suivantes** : nouveaux agents importés, nouvelles cessations, nouvelles observations, prochaines mises en demeure. Une échéance déjà fixée garde le délai en vigueur à sa date ; le délai appliqué est conservé sur chaque observation.
- La valeur 0 est acceptée pour les démonstrations. Avec un délai de réponse de 0 jour, l'échéance est le jour même et la mise en demeure intervient au contrôle du lendemain.
- L'âge de la majorité (18 ans, enfants mineurs à déclarer) reste un réglage de `application.yml` : il relève du Code de la famille, pas de la loi 54-06.
- `DELAI_RAPPEL_ECHEANCE` n'est **pas un délai légal** : c'est un réglage de la plateforme (S37), modifiable de la même façon dans chacun des trois services qui suivent une échéance. Il s'applique dès le rappel quotidien suivant (8 h, heure du Maroc), y compris aux échéances déjà fixées ; un rappel déjà parti ne repart pas.

## API

| Méthode | Chemin | Rôle requis | Effet |
|---|---|---|---|
| GET | `<service>/parametres-legaux` | tout utilisateur connecté | liste : `code`, `libelle`, `unite` (`JOURS`, `MOIS`), `valeur` en vigueur, `defaut`, `min`, `max`, `reference`, `modifie`, `modifieLe` |
| PUT | `<service>/parametres-legaux/{code}` | `ADMIN` | corps `{"valeur": 45}` ; 400 hors bornes, 404 code inconnu, 409 si un autre administrateur l'a modifié au même moment |

Exemple : `PUT /workflow/parametres-legaux/DELAI_REPONSE_OBSERVATION` avec `{"valeur": 45}`.

## Traçabilité

Chaque modification est tracée dans le journal d'audit (S67) : action `PARAMETRE_LEGAL`, administrateur, IP, date, code de réponse, avec **l'ancienne et la nouvelle valeur** dans `details`, par exemple `PUT /parametres-legaux/{code} : DELAI_REPONSE_OBSERVATION : 60 -> 45 jours`. Les tentatives refusées (403) sont journalisées aussi. La table `parametres_legaux` de chaque service garde la valeur, la date et l'auteur de la dernière modification.

## Ajouter un paramètre à un service

1. Déclarer un bean `DefinitionParametre` (code, libellé, unité, défaut, bornes, référence) dans la configuration du service.
2. Lire la valeur au moment de l'usage : `parametres.valeur(CODE)` (bean `ParametresLegaux`).
3. Le service doit définir `dop.parametres-legaux.chemin` et journaliser ce chemin (`dop.journal.chemins`).
