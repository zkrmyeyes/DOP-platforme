# ADR-0007 : annuaire Eureka et configuration centralisée sans secret (S61 / DODP-75)

- **Statut** : accepté
- **Contexte** : S61 demande des services enregistrés dans un annuaire (Eureka), une configuration centralisée
  (Spring Cloud Config) et aucun secret versionné. Jusqu'ici, `docker-compose.yml` passait à chaque service les
  adresses de sa base et des autres services, et la gateway connaissait l'adresse et le port de chaque service.
- **Décision** :
  - `discovery-service` (Eureka) et `config-service` (Spring Cloud Config) rejoignent `dop-net`, sans port publié,
    protégés par HTTP Basic (`EUREKA_PASSWORD`, `CONFIG_SERVER_PASSWORD` dans `.env`).
  - La configuration de la plateforme est le dossier versionné `config-repo/` (backend `native`), relu dans les PR
    comme du code. Un secret n'y figure que sous la forme `${VARIABLE}` sans valeur par défaut : le serveur la sert
    telle quelle et chaque service la résout dans son propre environnement. Un test bloque toute valeur en clair.
  - Chaque service s'inscrit sous son nom avec, pour adresse, son nom DNS sur `dop-net` ; la gateway route par
    `lb://nom-du-service`. `scoring-service` s'inscrit par l'API REST d'Eureka.
  - Un service démarré dans docker compose refuse de démarrer sans sa configuration (fail-fast) ; hors docker compose
    (tests, lancement local), il garde son seul `application.yml`, sans annuaire.
- **Alternatives écartées** :
  - *Valeurs chiffrées dans `config-repo/` (`{cipher}...`, clé de chiffrement du serveur)* : le serveur déchiffrerait
    et servirait les secrets en clair à quiconque a son mot de passe ; la clé de chiffrement deviendrait elle-même un
    secret de plus. Avec des `${VARIABLES}`, le serveur ne connaît aucun secret.
  - *Dépôt Git dédié pour la configuration* : la règle en production, mais le réseau des services n'a pas accès à
    Internet (S57) et un second dépôt compliquerait la démonstration. Le passage se fait par une seule propriété
    (`spring.cloud.config.server.git.uri`).
  - *Inscription par adresse IP* : après un redémarrage, le conteneur change d'adresse et l'ancienne pouvait rester
    dans l'annuaire jusqu'à l'expiration du bail. Le nom DNS reste valable et l'instance garde son identifiant.
  - *Consul* (annuaire et configuration en un seul outil) : outil hors de l'écosystème Spring Cloud Netflix demandé
    par S61, image supplémentaire à maintenir et à scanner.
  - *Appels entre services par l'annuaire* (`@LoadBalanced`) : la gateway en profite déjà ; les deux appels internes
    (declaration vers assujettis, document vers declaration) gardent une adresse fixe, désormais centralisée dans
    `config-repo/`.
- **Conséquences** : deux JVM de plus au démarrage (environ 30 s de plus avant que les services démarrent) ; un
  service ne peut pas redémarrer pendant une panne de `config-service` (Docker le relance jusqu'à son retour) ; la
  gateway continue de router pendant une panne de l'annuaire (registre gardé en mémoire). En production sur
  Kubernetes, l'annuaire et la configuration seraient ceux de la plateforme (Services, ConfigMaps, Secrets).
