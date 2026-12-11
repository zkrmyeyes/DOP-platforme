# Score de risque des déclarations (S34 à S36)

À chaque dépôt, avec le rapprochement (voir `rapprochement.md`), la déclaration reçoit un **score de risque de 0 à
100**. Le magistrat voit ses dossiers triés par score (S35) et, dans chaque dossier, les facteurs qui expliquent le
score (S36). Le score aide à **ordonner les contrôles** : il ne vaut pas décision, chaque dossier reste examiné.

| Story | Critère d'acceptation | Où |
|---|---|---|
| S34 (DODP-44) | score 0-100, modèle entraîné sur des données synthétiques | `scoring-service` (`app/modele.py`), appelé par `reconciliation-service` |
| S35 (DODP-45) | liste triable par score | `GET /workflow/dossiers?tri=risque`, sélecteur « Trier par » de la liste des dossiers |
| S36 (DODP-46) | facteurs principaux affichés | carte « Score de risque » du dossier : au plus 3 facteurs, avec leur part |

## Déroulé

```
reconciliation-service : écarts trouvés (S31) + contenu de la déclaration et totaux de la précédente
reconciliation-service ──POST /interne/score (7 indicateurs chiffrés)──▶ scoring-service
scoring-service ──▶ {score, niveau, facteurs, modele}
reconciliation-service ──POST /interne/rapprochements (écarts + risque)──▶ workflow-service
```

1. `declaration-service` ajoute au contenu interne du dépôt (`GET /interne/declarations/{id}/rapprochement`) le
   dépôt hors délai et les **totaux** de la déclaration déposée précédente du même agent (type, année, date,
   patrimoine, revenus), jamais son détail. Une première déclaration n'en a pas.
2. `reconciliation-service` calcule les indicateurs (`risque/Indicateurs.java`) et appelle `scoring-service` avec son
   compte de service (même mot de passe `RECONCILIATION_SERVICE_PASSWORD`). Aucun nom, CIN, ressort ni adresse ne
   part : seulement sept nombres.
3. `workflow-service` range le score avec le rapprochement (migration `V4__score_risque.sql`) : score et niveau en
   clair, pour trier ; facteurs chiffrés en AES-256-GCM, comme le détail des écarts. L'étape d'historique devient
   « Rapprochement avec les administrations (DGI, ANCFCC, NARSA) : 1 écart à examiner ; score de risque 47/100 (moyen) ».

## Indicateurs

| Indicateur (API) | Code du facteur | Calcul | Domaine du modèle |
|---|---|---|---|
| `ecartsImmobiliers` | `ECARTS_IMMOBILIERS` | titres fonciers ANCFCC non déclarés, rattachés par le CIN | 0 à 5 |
| `ecartsVehicules` | `ECARTS_VEHICULES` | véhicules NARSA non déclarés, rattachés par le CIN | 0 à 5 |
| `ecartsRevenus` | `ECARTS_REVENUS` | revenus déclarés inférieurs à ceux connus de la DGI | 0 à 1 |
| `ecartsParNom` | `ECARTS_PAR_NOM` | écarts rattachés par le seul nom (homonymie possible), comptés à part | 0 à 5 |
| `patrimoineSurRevenus` | `PATRIMOINE_SUR_REVENUS` | (biens immobiliers + biens mobiliers) / revenus annuels déclarés | 0 à 60 |
| `progressionPatrimoine` | `PROGRESSION_PATRIMOINE` | hausse du patrimoine depuis la précédente / (revenus annuels x années écoulées, au moins 1) ; 0 sans précédente | -2 à 10 |
| `depotHorsDelai` | `DEPOT_HORS_DELAI` | déclaration déposée après l'échéance légale | 0 ou 1 |

Les revenus sont ramenés à 1 000 DH au moins (pas de division par zéro), les rapports bornés à ±1 000. Une valeur
hors du domaine des profils d'entraînement y est ramenée par le modèle ; le facteur affiché garde la vraie valeur.
Une progression supérieure à 1 signifie que le patrimoine a augmenté plus que tous les revenus déclarés de la période.

## Modèle (`dop-risque-1`)

- **Données** : 6 000 profils synthétiques tirés au hasard avec une graine fixe (34) : aucune donnée réelle. Leur
  étiquette « dossier à risque » suit des hypothèses d'experts écrites dans `app/modele.py` (un bien, un véhicule ou
  des revenus que les administrations connaissent et que la déclaration ignore pèsent le plus ; un écart rattaché
  par le seul nom beaucoup moins ; un patrimoine élevé au regard des revenus, une hausse que les revenus
  n'expliquent pas et un dépôt tardif ajoutent au risque), avec du bruit. 22,8 % des profils sont à risque.
- **Algorithme** : régression logistique (scikit-learn) sur indicateurs standardisés, entraînée au démarrage du
  service (moins d'une seconde) : même graine, même modèle, sans fichier de modèle à livrer ni à protéger.
- **Qualité** : AUC de 0,865 sur 25 % des profils mis de côté (test : au moins 0,8).
- **Score** : probabilité d'être à risque x 100, arrondie. Niveaux : **faible** sous 40, **moyen** de 40 à 69,
  **élevé** à partir de 70.
- **Explication (S36)** : la contribution d'un indicateur est son poids appris multiplié par l'écart de sa valeur à
  la moyenne des profils (en écarts types). Les facteurs principaux sont les contributions positives les plus fortes
  (au plus 3, au-dessus de 0,05), avec leur part de la hausse en %. Un modèle linéaire a été préféré à un modèle plus
  opaque pour que chaque score s'explique exactement (voir `decisions/0009-score-de-risque-explicable.md`).

Poids appris (log-odds par écart type, tous positifs) : titres fonciers 1,13 ; revenus DGI 0,84 ; véhicules 0,82 ;
progression du patrimoine 0,69 ; patrimoine sur revenus 0,35 ; dépôt hors délai 0,21 ; écarts par le nom 0,20.
`GET /interne/modele` (compte de service) renvoie la fiche du modèle : version, données, AUC, poids, seuils.

**Limites** : un modèle entraîné sur des hypothèses ne fait que les reproduire ; il ne découvre rien. Les
qualifications des magistrats (S33 : écart confirmé ou faux positif) fourniraient à terme de vraies étiquettes pour
le réentraîner et mesurer sa qualité sur des cas réels.

## Écran du magistrat

- **Liste des dossiers** (S35) : colonne « Risque » (« Élevé : 82/100 », badge coloré et texte ; « Non calculé »
  avant le rapprochement) et sélecteur « Trier par » : date de dépôt (par défaut) ou score de risque, du plus élevé
  au plus faible ; les dossiers sans score viennent à la fin. La colonne triée porte `aria-sort`.
- **Dossier** (S34, S36) : carte « Score de risque » dans la section du rapprochement : score, niveau, rappel que le
  modèle est entraîné sur des données synthétiques et ne vaut pas décision, puis les facteurs principaux, chacun
  avec la valeur de la déclaration et sa part, par exemple « Patrimoine élevé au regard des revenus déclarés :
  patrimoine déclaré égal à 6,4 années de revenus (30 % de la hausse du score) ».

## API

| Service | Point d'entrée | Rôle |
|---|---|---|
| workflow-service (gateway `/workflow`) | `GET /dossiers?tri=risque` | dossiers du ressort par score décroissant (`tri=depot` par défaut ; autre valeur : 400) ; chaque ligne porte `scoreRisque` et `niveauRisque` |
| workflow-service (gateway `/workflow`) | `GET /dossiers/{id}/rapprochement` | `risque` : `score`, `niveau`, `libelleNiveau`, `facteurs` (`code`, `libelle`, `valeur`, `part`), `modele` ; `null` sans score |
| scoring-service (interne) | `POST /interne/score` | 7 indicateurs ; 422 pour un champ inconnu (aucune donnée nominative acceptée) ou hors bornes |
| scoring-service (interne) | `GET /interne/modele` | fiche du modèle |

`scoring-service` n'a pas de documentation interactive (`/docs`, `/openapi.json` désactivés) ; la gateway route
`/scoring/**` mais répond 404 à tout chemin `interne` : seule `/scoring/health` y répond.

## Sécurité

- Compte de service en HTTP Basic sur `/interne/**`, comparé en temps constant ; sans mot de passe d'au moins
  16 caractères, `scoring-service` répond 503 (il n'ouvre jamais ses points d'entrée internes sans protection).
- Minimisation : seuls des nombres sont envoyés au modèle ; `workflow-service` refuse un facteur inconnu, cité deux
  fois, ou un score hors de 0 à 100 (400), et chiffre les facteurs au repos.
- Le score n'apparaît ni dans les notifications (S32) ni dans les journaux.
- Dépendances Python verrouillées : versions directes dans `requirements.in`, verrou complet dans `requirements.txt`
  (dépendances transitives comprises, empreintes SHA-256, généré par pip-compile), installé en roues binaires
  seulement (`pip install --require-hashes --only-binary=:all:`) : aucune version non vérifiée, aucun script
  d'installation exécuté, dans l'image comme en CI. Dependabot propose les mises à jour et régénère les verrous ;
  outils de test à part (`requirements-dev.in`, verrou `requirements-dev.txt`), absents de l'image.

## Pannes

`scoring-service` indisponible : le dépôt est retenté comme pour les autres services appelés (6 essais), puis part
en lettre morte ; aucun rapprochement n'est envoyé sans score. Réponse invalide (score hors bornes, sans niveau) ou
indicateurs refusés (422) : refus définitif, en lettre morte.

## Démonstration

Les six témoins de `scripts/donnees-synthetiques.py --temoins` (voir `rapprochement.md`) donnent :

| Témoin | Écarts | Indicateurs principaux | Score attendu |
|---|---|---|---|
| Nadia Alaoui (ZZ90001) | 0 | patrimoine 6,4 années de revenus | 5, faible |
| Soufiane Errami (ZZ90005) | 1 par le nom | 1 écart par le nom | 12, faible |
| Karim Chraibi (ZZ90004) | 1 DGI | revenus sous-déclarés | 44, moyen |
| Omar Berrada (ZZ90003) | 1 NARSA | 1 véhicule, patrimoine 7,8 années | 46, moyen |
| Imane Tazi (ZZ90002) | 1 ANCFCC | 1 titre foncier | 47, moyen |
| Hicham Lahlou (ZZ90006) | 3 | titre, véhicule et revenus | 100, élevé |

Le script échoue si un témoin n'a pas de score, ou si Hicham Lahlou n'a pas le plus élevé et Nadia Alaoui le plus
faible. Trier la liste par risque (compte magistrat de CRC_RABAT) les montre dans cet ordre.

## Tests

- `scoring-service` (`tests/test_score.py`) : profils et modèle identiques d'une exécution à l'autre, AUC, chaque
  indicateur augmente le risque, écart par le nom moins lourd qu'un écart par le CIN, niveaux, facteurs ordonnés,
  valeurs ramenées au domaine, ordre des témoins, compte de service (401, 503), refus des champs nominatifs (422).
- `reconciliation-service` : `IndicateursTest` (calcul et bornes), `RapprochementFlowTests` (indicateurs envoyés,
  score transmis, renouvellement, scoring indisponible ou réponse invalide).
- `declaration-service` : `RapprochementInterneTests` (déclaration précédente et dépôt hors délai).
- `workflow-service` : `RapprochementFlowTests` (score reçu, affiché, historisé, facteurs chiffrés, tri par risque
  avec et sans statut, pagination, autre ressort, refus des scores invalides).
- Frontend : `magistrat.test.tsx` (colonne et tri par risque, carte du score et facteurs) ; maquettes d'API (S83).
- Stack complète (`dast.yml`) : le test de fumée vérifie le score du dépôt de test, le tri par risque et le 404 de
  `/scoring/interne/score` ; le chargement des témoins vérifie leurs scores.
