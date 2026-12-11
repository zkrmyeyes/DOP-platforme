# ADR-0009 : score de risque explicable, calculé avec le rapprochement (S34 à S36 / DODP-44 à DODP-46)

- **Statut** : accepté
- **Contexte** : S34 demande un score de risque de 0 à 100 « à partir de l'évolution du patrimoine », par un modèle
  entraîné sur des données synthétiques, S35 de trier les dossiers par score, S36 d'afficher les facteurs qui
  expliquent un score élevé. Aucune donnée réelle n'existe : ni déclarations passées, ni contrôles qualifiés. Le
  score sert un magistrat qui doit pouvoir le justifier, et touche à des données de patrimoine.
- **Décision** :
  - **Régression logistique** sur sept indicateurs standardisés (`scoring-service`, scikit-learn), entraînée au
    démarrage sur 6 000 profils synthétiques tirés avec une graine fixe, étiquetés par des hypothèses d'experts
    écrites dans le code. Score = probabilité x 100 ; niveaux faible (< 40), moyen (40 à 69), élevé (≥ 70).
  - **Explication exacte** : pour un modèle linéaire, la contribution de chaque indicateur au score (poids x écart à
    la moyenne) se calcule sans approximation ; les trois plus fortes contributions positives sont les facteurs
    affichés, avec leur part de la hausse.
  - **Calcul pendant le rapprochement** : `reconciliation-service`, qui a déjà les écarts et le contenu déchiffré,
    calcule les indicateurs et appelle `scoring-service` (compte de service, `/interne/score`) avant de remettre le
    résultat à `workflow-service`. Le score voyage et se range avec le rapprochement : un seul message, un seul
    rattachement au dossier.
  - **Minimisation** : seuls sept nombres vont au modèle (aucune identité) ; `workflow-service` garde le score en clair
    pour trier, les facteurs chiffrés au repos.
- **Alternatives écartées** :
  - *Forêt aléatoire ou gradient boosting* : un peu plus de pouvoir sur des données réelles, mais des explications
    approchées (SHAP) et une dépendance de plus ; sur des étiquettes synthétiques issues d'une règle presque linéaire,
    aucun gain mesurable (AUC de 0,865 pour la régression).
  - *Modèle entraîné hors ligne et livré en fichier (pickle)* : un artefact binaire à versionner et à protéger
    (désérialiser un pickle exécute du code) ; l'entraînement au démarrage prend moins d'une seconde et reste
    identique d'un démarrage à l'autre.
  - *Score calculé par workflow-service, ou à la demande à l'affichage* : il faudrait les indicateurs (patrimoine,
    revenus, déclaration précédente) dans workflow-service, qui n'en a pas besoin pour le suivi ; un score recalculé à
    chaque affichage ne permettrait pas de trier en base.
  - *Score enregistré sur le dossier* : le dossier a un verrou optimiste (version) que l'arrivée du score aurait
    incrémenté pendant qu'un magistrat le traite (409 inattendu). Le tri joint le rapprochement, qui ne change plus.
- **Conséquences** : le rapprochement attend `scoring-service` (panne : nouveaux essais, puis lettre morte ; aucun
  rapprochement sans score) ; un dossier reçu avant S34 n'a pas de score et vient en fin de liste triée. Le modèle
  ne fait que reproduire les hypothèses de ses données : il aide à ordonner les contrôles, il ne décide rien. Les
  qualifications des magistrats (S33) donneront plus tard de vraies étiquettes pour le réentraîner et le mesurer.
