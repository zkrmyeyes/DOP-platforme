# ADR-0006 : TLS 1.3 en bordure, réseau isolé entre les services (S57 / DODP-71)

- **Statut** : accepté
- **Contexte** : NF-01 et S57 demandent une gateway en HTTPS TLS 1.3 uniquement, et un trafic entre services « chiffré
  ou passant par un réseau isolé documenté », avec des certificats de test générés et jamais versionnés.
- **Décision** :
  - Les deux seuls ports publiés (frontend 3000, gateway 8443) ne parlent que HTTPS, TLS 1.3 uniquement. Le frontend
    relaie `/api` vers la gateway en TLS 1.3 en vérifiant son certificat.
  - Les services, PostgreSQL, RabbitMQ et Redis sont sur le réseau Docker `dop-net`, déclaré `internal` : ni port
    publié, ni accès à Internet. Le trafic y reste en HTTP. Seule la gateway est à la fois sur `dop-net` et sur le
    réseau d'entrée `dop-edge`.
  - Les certificats sont générés au premier démarrage par une tâche ponctuelle (`tls-init`) dans un volume Docker, avec
    une autorité de test dont la clé est détruite aussitôt et dont les noms sont limités (`nameConstraints`).
  - Des règles Conftest empêchent de revenir en arrière (réseau non isolé, service interne sur un réseau ouvert).
- **Alternatives écartées** :
  - *mTLS entre tous les services* : un certificat et une clé par service, la confiance dans l'autorité dans dix
    services Spring, le service Python, PostgreSQL, RabbitMQ et Redis, plus le renouvellement de l'ensemble. Coût
    élevé pour un trafic qui ne quitte jamais un réseau sans accès extérieur, dans un démonstrateur à données
    synthétiques.
  - *Certificats versionnés ou intégrés aux images* : contraire au critère « jamais versionnés » ; une clé privée dans
    le dépôt public serait compromise de fait.
  - *Autorité conservée pour renouveler sans réimport* : sa clé, lisible dans le volume, permettrait de signer d'autres
    certificats ; renouveler une fois par an avec une nouvelle autorité est acceptable pour une démonstration.
  - *HSTS* : servi sur `localhost`, l'en-tête imposerait HTTPS à tous les ports de `localhost` dans le navigateur.
- **Conséquences** : le navigateur et les clients doivent faire confiance à l'autorité de test (`scripts/tls-ca.sh`,
  `docs/tls.md`) ; `notification-service` n'atteint un SMTP que s'il est sur `dop-net` ; en production, le
  chiffrement interne reviendrait à un maillage de services (mTLS automatique) ou aux NetworkPolicies de Kubernetes,
  et les certificats publics à une autorité reconnue (ACME).
