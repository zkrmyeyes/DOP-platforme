# docs

Documentation technique de la plateforme DOP : architecture, guide de déploiement, dossier de conception UML,
documentation par sujet et décisions d'architecture.

## Pour commencer

- [`architecture.md`](architecture.md) : architecture technique (S76, livrable 4) : services, flux, sécurité par
  couche, données, résilience, chaîne CI/CD, limites connues.
- [`guide-deploiement.md`](guide-deploiement.md) : installation pas à pas avec le résultat attendu de chaque étape,
  exploitation (arrêt, mise à jour, réinitialisation), dépannage et grille de validation (S76).
- [`uml/`](uml/README.md) : dossier de conception UML (S75, livrable 1) : cas d'utilisation des 4 acteurs, classes des
  services principaux, séquences du dépôt et du contrôle par le magistrat, états du dossier, déploiement. Vérifié
  contre le code par la CI.
- [`scenario-demo.md`](scenario-demo.md) : scénario de démonstration de la soutenance (S78, livrable 6) : préparation
  la veille, six scènes minutées sur les données synthétiques, plan B, grille de répétition, remise à zéro. Vérifié
  contre l'interface et le script de données par la CI.
- [`decisions/`](decisions/) : décisions d'architecture (ADR 0001 à 0012), résumées dans
  [`architecture.md`](architecture.md#7-décisions-darchitecture).

## Par sujet

| Document | Sujet |
|---|---|
| [`assujettis.md`](assujettis.md) | listes nominatives d'assujettis, import, validation par l'autorité de tutelle |
| [`workflow.md`](workflow.md) | cycle de contrôle : dossier de suivi, examen, observations, mise en demeure, parquet |
| [`parametres-legaux.md`](parametres-legaux.md) | délais de la loi 54-06 modifiables par l'administrateur |
| [`rapprochement.md`](rapprochement.md) | rapprochement avec la DGI, l'ANCFCC et la NARSA, écarts et leur qualification |
| [`score-risque.md`](score-risque.md) | score de risque, fiche du modèle, tri par risque et facteurs |
| [`evenements.md`](evenements.md) | événements RabbitMQ, table d'envoi, journal des accès, notifications |
| [`bases-de-donnees.md`](bases-de-donnees.md) | une base PostgreSQL par service, migrations Flyway |
| [`configuration-centralisee.md`](configuration-centralisee.md) | annuaire Eureka et configuration centralisée sans secret |
| [`resilience.md`](resilience.md) | redémarrage indépendant des services et test de pannes |
| [`securite.md`](securite.md) | outils DevSecOps, chiffrement, confidentialité, risques acceptés, procédures |
| [`rbac-abac.md`](rbac-abac.md) | matrice des accès par rôle et par ressort, et ses tests |
| [`tls.md`](tls.md) | HTTPS TLS 1.3, certificats de test, réseau isolé |
| [`secrets-management.md`](secrets-management.md) | où vivent les secrets, inventaire, génération du `.env` |
| [`ci-cd.md`](ci-cd.md) | pipeline CI/CD et ses contrôles |
| [`donnees-synthetiques.md`](donnees-synthetiques.md) | jeu de données de démonstration |
| [`exemples/`](exemples/) | fichier d'exemple pour l'import des assujettis |

[`ETAT-AVANCEMENT.md`](ETAT-AVANCEMENT.md) résume l'état du projet : ce qui est terminé, ce qui reste et les
perspectives d'industrialisation. Le détail se suit dans Jira et dans les pull requests.
