# Rapprochement avec les administrations (S31 à S33)

À chaque dépôt, `reconciliation-service` compare la déclaration avec ce que trois administrations connaissent de
l'agent, puis rattache le résultat au dossier de suivi. Le magistrat du ressort est prévenu des écarts, en lit le
détail et qualifie chacun : **faux positif** ou **confirmé**, avec un motif tracé dans l'historique du dossier.

| Administration | Données comparées | Écart détecté |
|---|---|---|
| DGI (impôts) | revenus imposables de l'année des revenus déclarés | revenus déclarés inférieurs de plus de 10 % **et** de plus de 10 000 DH |
| ANCFCC (conservation foncière) | titres fonciers de l'agent (nature, commune, superficie, date d'acquisition) | titre acquis avant le dépôt sans bien immobilier déclaré dans la même commune, à 10 % près de superficie |
| NARSA (sécurité routière) | véhicules immatriculés au nom de l'agent | véhicule immatriculé avant le dépôt sans véhicule déclaré (même immatriculation, ou même marque et modèle) |

Les connecteurs sont **simulés** (S31 : « connecteurs mockés avec données de test ») : ils lisent des fiches de test
dans `reconciliation-service/src/main/resources/simulations/` (`dgi.json`, `ancfcc.json`, `narsa.json`). Un vrai
connecteur remplacerait une classe `Connecteur*` sans toucher à la comparaison ni au reste de la chaîne.

Règles volontairement tolérantes (texte libre saisi par l'agent : accents, casse et ponctuation ignorés ; un bien
déclaré ne couvre qu'une fiche). Un écart n'est pas une accusation : c'est une différence à vérifier.

Avec le résultat, la déclaration reçoit un **score de risque** de 0 à 100 (S34 à S36), calculé par `scoring-service`
à partir des écarts, du patrimoine, des revenus et de leur évolution : voir `score-risque.md`.

## Déroulé

```
declaration-service ──"declaration.soumise"──▶ file dop.reconciliation.depots ──▶ reconciliation-service
reconciliation-service ──POST /interne/assujettis/identite──▶ assujettis-service     (CIN, nom, prénom)
reconciliation-service ──GET /interne/declarations/{id}/rapprochement──▶ declaration-service (contenu déchiffré)
reconciliation-service : connecteurs DGI, ANCFCC, NARSA (simulés) + comparaison
reconciliation-service ──POST /interne/score──▶ scoring-service (7 indicateurs chiffrés : score, facteurs, S34)
reconciliation-service ──POST /interne/rapprochements──▶ workflow-service (sources interrogées, écarts, score)
workflow-service ──"rapprochement.ecarts-detectes"──▶ file dop.notification.ecarts ──▶ notification-service
```

1. L'annonce du dépôt (`declaration.soumise`, voir `evenements.md`) arrive aussi dans `dop.reconciliation.depots`.
2. `reconciliation-service` lit l'identité de l'agent dans `assujettis-service` (par l'adresse de son compte, dans le
   corps de la requête, jamais dans l'URL) et le contenu de la déclaration dans `declaration-service`.
3. Il interroge les trois connecteurs, compare, fait calculer le score de risque par `scoring-service` (S34), puis
   envoie le résultat à `workflow-service`. Il ne conserve rien.
4. `workflow-service` enregistre le résultat (détail et référence des écarts chiffrés en AES-GCM, comme les
   observations) et le rattache au dossier de suivi : une étape « Rapprochement avec les administrations (DGI,
   ANCFCC, NARSA) : N écart(s) à examiner » s'ajoute à l'historique.
5. S'il y a des écarts, l'annonce `rapprochement.ecarts-detectes` crée une notification pour **les magistrats du
   ressort du dossier** (S32) : chacun la reçoit dans son centre de notifications, avec un lien vers le dossier.

Le dossier (ouvert par sa propre file, `dop.workflow.dossiers`) et le résultat peuvent arriver dans n'importe quel
ordre : le rattachement se fait dès que les deux sont là, à l'arrivée de l'un ou de l'autre, et une tâche planifiée (toutes les 5 minutes,
`dop.workflow.rapprochements.cron`) rattrape un rattachement interrompu. Une réservation atomique en base garantit
une seule étape d'historique et une seule notification par dépôt. Un résultat reçu deux fois est ignoré (200).

## Écran du magistrat

- **Liste des dossiers** : colonne « Écarts à examiner » (nombre d'écarts pas encore qualifiés, « Rapprochement en
  cours » tant que le résultat n'est pas arrivé) ; colonne « Risque » et tri par score (S35, voir `score-risque.md`).
- **Dossier** (S32) : section « Rapprochement avec les administrations » : date, administrations interrogées, score de
  risque et ses facteurs principaux (S34, S36), puis une carte par écart : nature, administration, référence (titre
  foncier, immatriculation, année des revenus), détail chiffré de la différence, rattachement à l'agent.
- **Homonymie** (S33) : une fiche sans CIN (titre foncier ancien, par exemple) n'est rattachée à l'agent que par son
  nom. L'écart l'indique (« Par le nom seul (homonymie possible) ») et invite à vérifier avant de confirmer.
- **Qualification** (S33) : une fois l'examen ouvert, et tant que le dossier n'est pas définitif (clôturé ou transmis
  au parquet), le magistrat choisit « Faux positif » ou « Confirmé » et donne un motif (3 à 1 000 caractères). Il
  peut revoir sa qualification : chaque décision est gardée (décision, motif, magistrat, date) et s'ajoute à
  l'historique du dossier (« Écart n° 12 (Bien immobilier non déclaré, ANCFCC) : faux positif »).

## API

Via la gateway (préfixe `/workflow`), magistrat du ressort du dossier seulement (404 pour un autre ressort, 403 sans
ressort) :

| Point d'entrée | Rôle |
|---|---|
| `GET /dossiers/{id}/rapprochement` | sources, écarts et décisions, score de risque (`risque`, S34) ; `"effectue": false` tant que le résultat n'est pas arrivé |
| `POST /dossiers/{id}/ecarts/{ecartId}/decision` | `{"decision": "FAUX_POSITIF" \| "CONFIRME", "motif": "..."}` ; renvoie le rapprochement à jour. 409 avant l'ouverture de l'examen ou sur un dossier définitif |
| `GET /dossiers` | chaque dossier porte `ecartsAExaminer` (`null` : rapprochement en cours), `scoreRisque` et `niveauRisque` ; `?tri=risque` : par score décroissant (S35) |

Points d'entrée internes (réseau `dop-net` seulement, compte de service `reconciliation-service`) :

| Service | Point d'entrée | Réponse |
|---|---|---|
| assujettis-service | `POST /interne/assujettis/identite` `{"email": "..."}` | CIN, nom et prénom de l'agent ; 404 s'il n'est sur aucune liste |
| declaration-service | `GET /interne/declarations/{id}/rapprochement` | biens, véhicules et revenus de la déclaration déposée, dépôt hors délai, totaux de la déclaration précédente (S34) ; 404 pour un brouillon |
| scoring-service | `POST /interne/score` | score de 0 à 100, niveau, facteurs principaux (S34, S36) |
| workflow-service | `POST /interne/rapprochements` | 201 (enregistré), 200 (déjà reçu) |

## Sécurité

- **Appels entre services** : les points d'entrée `/interne/**` ont leur propre chaîne de sécurité (`dop-commons`,
  `AppelsInternesAutoConfiguration`) : HTTP Basic avec un compte de service (rôle `SERVICE`), mot de passe haché en
  BCrypt au démarrage. Aucun jeton d'utilisateur ne les ouvre (401). Le mot de passe, `RECONCILIATION_SERVICE_PASSWORD`,
  est dans `.env` (jamais versionné ni servi par `config-service`) ; un service à qui il manque refuse de démarrer.
- **Jamais via la gateway** : `CheminsInternesFilter` répond 404 à tout chemin dont un segment est `interne`
  (quelle que soit la casse ou l'encodage), avant tout routage.
- **Journal des accès** (S67) : chaque appel interne est journalisé par le service appelé (actions
  `CONSULTATION` et `RAPPROCHEMENT`), comme chaque qualification (`DECISION_ECART`).
- **Données** : `reconciliation-service` ne garde rien et ne journalise que le numéro de dépôt et le nombre
  d'écarts ; ni CIN, ni nom, ni contenu. Le détail des écarts et les motifs sont chiffrés dans la base du workflow.

## Pannes

- Service appelé indisponible (`scoring-service` compris) : le dépôt est retenté 6 fois (2 s, 4 s, 8 s, 16 s, 30 s),
  puis part dans `dop.reconciliation.depots.dlq` (contrôlée par la CI : aucune lettre morte attendue).
- Annonce invalide, agent ou déclaration introuvable (404) : refus définitif, sans nouvel essai, en lettre morte.
- `reconciliation-service` arrêté : les dépôts attendent dans la file et sont traités à son retour.

## Données de démonstration

`scripts/donnees-synthetiques.py --temoins` (voir `donnees-synthetiques.md`) ajoute six agents témoins du ressort
CRC_RABAT, dont les CIN figurent dans les fiches simulées. Leurs dossiers restent ouverts pour la démonstration :

| Témoin | CIN | Écarts attendus |
|---|---|---|
| Nadia Alaoui | ZZ90001 | 0 : appartement, véhicule et revenus déclarés |
| Imane Tazi | ZZ90002 | 1 : terrain de Témara non déclaré (ANCFCC) |
| Omar Berrada | ZZ90003 | 1 : Toyota Land Cruiser non déclaré (NARSA) |
| Karim Chraibi | ZZ90004 | 1 : revenus sous-déclarés (DGI) |
| Soufiane Errami | ZZ90005 | 1 : villa de Kénitra d'un titre sans CIN, rattachée par le nom (homonyme : faux positif attendu) |
| Hicham Lahlou | ZZ90006 | 3 : villa de Témara (ANCFCC), Mercedes-Benz Classe G (NARSA), revenus (DGI) |

Leurs scores de risque attendus (de 5 pour Nadia Alaoui à 100 pour Hicham Lahlou) sont dans `score-risque.md`.

## Tests

- `reconciliation-service` : `ComparateurTest` (règles de comparaison), `RapprochementFlowTests` (appels internes
  simulés par `MockRestServiceServer` : identité, contenu, résultat envoyé, homonyme, 404 en refus définitif, panne
  retentée, politique de nouvel essai), `ProprietesRapprochementTest`.
- `workflow-service` : `RapprochementFlowTests` (enregistrement idempotent, rattachement dans les deux ordres et
  rattrapage, notification, consultation, qualification et historique, refus avant l'examen et sur un dossier
  définitif, autre ressort).
- `notification-service` : `NotificationsRessortFlowTests` (notification des magistrats du ressort, une seule par
  dossier, jamais pour un autre ressort ou un autre rôle).
- `assujettis-service` et `declaration-service` : `IdentiteInterneTests`, `RapprochementInterneTests`.
- `api-gateway` : `RoutesCentraliseesTests.internal_endpoints_of_the_services_are_never_reachable_through_the_gateway`.
- Matrices des accès (`MatriceAccesTests`, voir `rbac-abac.md`) : points d'entrée internes fermés à tout jeton
  d'utilisateur, ouverts au seul compte de service.
- Frontend : `magistrat.test.tsx` (liste, rapprochement en cours, écarts, homonymie, qualification, refus du serveur,
  dossier définitif).
- Stack complète (`dast.yml`) : le test de fumée attend le rapprochement du dépôt de test (trois sources, aucun
  écart) et vérifie que `/workflow/interne/...` répond 404 ; le chargement des données synthétiques avec `--temoins`
  échoue si un témoin n'a pas le nombre d'écarts attendu ; aucune lettre morte dans les files. Tests du score de
  risque : `score-risque.md`.
