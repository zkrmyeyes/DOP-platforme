# Dossier de conception UML (S75, livrable 1)

Ce dossier décrit la plateforme DOP en UML : qui l'utilise et pour quoi faire (cas d'utilisation), comment ses
principaux services sont construits (classes), comment se déroulent le dépôt d'une déclaration et son contrôle par un
magistrat (séquences), le cycle de vie d'un dossier (états) et son déploiement.

| Critère d'acceptation (DODP-89) | Diagrammes |
|---|---|
| Cas d'utilisation, 4 acteurs | [1 à 4](#1-cas-dutilisation) : les 4 rôles de l'application (déclarant, autorité de tutelle, magistrat, administrateur) |
| Classes des services principaux | [5 à 8](#2-classes-des-services-principaux) : declaration-service, workflow-service, reconciliation-service et scoring-service, auth-service et assujettis-service |
| Séquences : soumission, contrôle magistrat | [9 et 10](#3-séquences) |
| En complément | [11](#4-états-du-dossier-de-suivi) états du dossier, [12](#5-déploiement) déploiement |

Les diagrammes sont écrits en PlantUML (`docs/uml/*.puml`) et leurs images SVG sont versionnées (`docs/uml/svg/`).
**Ils sont vérifiés contre le code à chaque pull request** (`scripts/tests/test_uml.py`, job « Test des scripts ») :

- chaque image est générée depuis exactement le source du diagramme (le source est embarqué dans le SVG) ;
- les 4 acteurs sont les valeurs de l'énumération `Role` d'auth-service ;
- chaque classe, attribut, méthode et valeur d'énumération des diagrammes de classes existe dans le code (84 types,
  378 membres aujourd'hui) ;
- chaque appel HTTP des diagrammes de séquence correspond à un point d'entrée d'un contrôleur.

Un diagramme qui ne suit plus le code fait donc échouer la CI, comme un test.

## 1. Cas d'utilisation

| Acteur | Rôle (`Role`) | Qui | Accès |
|---|---|---|---|
| Déclarant | `DECLARANT` | agent public assujetti à la déclaration du patrimoine | ses propres déclarations, pièces, récépissés, dossiers et notifications |
| Autorité de tutelle | `AUTORITE_TUTELLE` | administration employeur | listes d'assujettis et conformité des dépôts |
| Magistrat | `MAGISTRAT` | Cour des comptes ou cour régionale des comptes | déclarations déposées et dossiers de **son ressort** seulement |
| Administrateur | `ADMIN` | exploitant de la plateforme | comptes, délais légaux, journal d'audit ; aucun contenu métier |

Acteurs secondaires (systèmes) : les **administrations** DGI, ANCFCC et NARSA (connecteurs simulés, fiches de test) et
l'**horloge** des tâches planifiées (contrôle des délais, rappels).

![Les 4 acteurs et l'accès à la plateforme](svg/01-cas-utilisation-acces.svg)

![Déclaration du patrimoine](svg/02-cas-utilisation-declarant.svg)

![Contrôle des déclarations](svg/03-cas-utilisation-controle.svg)

![Listes d'assujettis et administration](svg/04-cas-utilisation-gestion.svg)

## 2. Classes des services principaux

Conventions : `«Entity»` pour une entité JPA (une table de la base du service), `«chiffré»` pour un attribut chiffré
au repos en AES-256-GCM, `«Service»` pour un service Spring. Les services ne partagent aucune base (S59) : entre deux
services, un lien passe par un identifiant (`declarationId`, e-mail du déclarant), jamais par une clé étrangère.

**declaration-service** : la déclaration et ses sections, le dépôt et l'appel à assujettis-service qui le précède.

![Classes de declaration-service](svg/05-classes-declaration.svg)

**workflow-service** : le dossier de suivi de chaque dépôt, son historique, les observations, le rapprochement reçu,
ses écarts qualifiés et le score de risque.

![Classes de workflow-service](svg/06-classes-controle.svg)

**reconciliation-service et scoring-service** : le rapprochement de chaque dépôt avec les administrations (sans
base : rien n'est conservé) et le modèle de score (Python).

![Classes du rapprochement et du score de risque](svg/07-classes-rapprochement.svg)

**auth-service et assujettis-service** : comptes, rôles et double authentification ; listes d'assujettis et
conformité des dépôts.

![Classes d'auth-service et d'assujettis-service](svg/08-classes-comptes-assujettis.svg)

## 3. Séquences

**Dépôt d'une déclaration.** La réponse au déclarant ne dépend que de declaration-service et d'assujettis-service ;
le reste se déroule ensuite, à partir de l'annonce `declaration.soumise` écrite dans la même transaction que le dépôt
(table d'envoi) : un dépôt refusé n'est jamais annoncé, et un service arrêté traite l'annonce à son redémarrage.

![Dépôt d'une déclaration et traitements déclenchés](svg/09-sequence-soumission.svg)

**Contrôle par le magistrat du ressort**, de la connexion avec double authentification à la clôture ou à la
transmission au parquet. Chaque service vérifie lui-même le jeton (rôle et ressort) ; un dossier d'un autre ressort
répond 404.

![Contrôle d'une déclaration par le magistrat du ressort](svg/10-sequence-controle-magistrat.svg)

## 4. États du dossier de suivi

![États du dossier de suivi d'une déclaration](svg/11-etats-dossier.svg)

## 5. Déploiement

Démonstration avec docker compose : seuls l'interface (3000) et la gateway (8443) publient un port, en HTTPS
(TLS 1.3) ; les services, la base, le broker et le cache sont sur un réseau interne sans accès à Internet.

![Déploiement de la plateforme DOP](svg/12-deploiement.svg)

## Modifier un diagramme

1. Modifier le fichier `.puml` (syntaxe : <https://plantuml.com/fr/>).
2. Régénérer les images (Java 17 ou plus ; PlantUML, édition MIT, est téléchargé depuis Maven Central et son
   empreinte SHA-256 vérifiée) :

   ```bash
   python3 scripts/uml.py generer                 # SVG dans docs/uml/svg/
   python3 scripts/uml.py generer --png /tmp/uml  # et des PNG pour le rapport ou le diaporama
   ```

3. Vérifier, sans Java (ce que fait la CI) : `python3 scripts/uml.py verifier`.
4. Commiter le `.puml` et son `.svg` ensemble.

Pour aller plus loin : `docs/workflow.md` (cycle de contrôle), `docs/rapprochement.md` et `docs/score-risque.md`
(rapprochement et score), `docs/evenements.md` (annonces RabbitMQ), `docs/rbac-abac.md` (matrice des accès),
`docs/decisions/` (choix d'architecture).
