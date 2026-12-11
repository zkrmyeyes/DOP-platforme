# ADR-0008 : rapprochement asynchrone et appels internes entre services (S31 à S33 / DODP-41 à DODP-43)

- **Statut** : accepté
- **Contexte** : S31 demande de comparer chaque déclaration déposée avec les données de la DGI, de l'ANCFCC et de la
  NARSA (connecteurs simulés), S32 de prévenir le magistrat des écarts et d'en montrer le détail, S33 de les qualifier
  (faux positif ou confirmé) avec un historique. Le contenu des déclarations est dans `declaration-service` (chiffré),
  l'identité de l'agent (CIN) dans `assujettis-service`, le dossier de suivi dans `workflow-service`. Jusqu'ici, les
  seuls appels entre services relayaient le jeton de l'utilisateur ; ici, aucun utilisateur n'est à l'origine du
  traitement.
- **Décision** :
  - `reconciliation-service` consomme l'annonce du dépôt (`declaration.soumise`, file `dop.reconciliation.depots`) :
    le dépôt ne dépend ni de sa disponibilité ni de celle des administrations, et une panne se rattrape par les
    nouveaux essais puis la file de lettres mortes.
  - Il ne stocke rien : il lit l'identité et le contenu par des **points d'entrée internes** (`/interne/**`), compare,
    puis remet le résultat à `workflow-service`, qui le garde (chiffré) avec le dossier et les décisions du magistrat.
  - Les points d'entrée internes ont une chaîne de sécurité à part (`dop-commons`, activée par `dop.interne.actif`) :
    HTTP Basic avec un **compte de service** par appelant, rôle `SERVICE`, mot de passe dans `.env`. La gateway
    refuse tout chemin `interne` (404), et chaque appel est journalisé (S67).
  - La notification vise **le ressort** du dossier : notification-service ne connaît pas les comptes des magistrats,
    il garde une notification de ressort et en fait la copie personnelle de chaque magistrat de ce ressort (lu dans
    son JWT) à sa première lecture ; chacun la marque lue pour lui seul.
  - Le dossier (ouvert par la file `dop.workflow.dossiers`) et le résultat (remis par reconciliation-service) arrivent
    dans n'importe quel ordre : le rattachement se fait à l'arrivée du second, protégé par une réservation atomique en
    base (une seule étape d'historique, une seule notification), avec une tâche de rattrapage planifiée.
- **Alternatives écartées** :
  - *Appel synchrone au dépôt* (declaration-service appelle reconciliation-service) : le dépôt échouerait ou
    attendrait quand une administration est lente ou absente ; le rapprochement n'est pas une condition du dépôt.
  - *Relayer un jeton d'utilisateur, ou un JWT « de service » signé avec la clé des utilisateurs* : un jeton de
    service accepté par les chaînes des utilisateurs ouvrirait tous leurs points d'entrée ; une fuite de la clé
    servirait les deux usages. Le compte de service ne donne accès qu'à `/interne/**`, et seulement là.
  - *mTLS entre services* : la bonne cible en production (avec un maillage de services), mais une autorité, des
    certificats par service et leur rotation en plus pour le démonstrateur ; le réseau `dop-net` est déjà isolé (S57).
  - *Comparaison dans workflow-service* : il devrait connaître les CIN et le contenu déchiffré des déclarations, dont
    il n'a pas besoin pour le suivi ; `reconciliation-service` les tient en mémoire le temps d'un dépôt seulement.
  - *Une notification par magistrat, envoyée par workflow-service* : il faudrait la liste des magistrats d'un ressort,
    détenue par auth-service ; un magistrat affecté plus tard ne verrait pas les écarts déjà signalés.
- **Conséquences** : un secret de plus (`RECONCILIATION_SERVICE_PASSWORD`, partagé par l'appelant et les trois
  services appelés) ; le rapprochement arrive quelques secondes après le dépôt (« Rapprochement en cours » d'ici là) ;
  un connecteur réel (convention avec chaque administration, API ou échange de fichiers) remplacerait une classe
  `Connecteur*` sans changer la chaîne. Les règles de comparaison sont volontairement simples et tolérantes : le
  magistrat juge chaque écart, et peut revenir sur sa qualification tant que le dossier n'est pas définitif.
