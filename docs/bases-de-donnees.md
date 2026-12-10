# Bases de données (S59 / DODP-73)

Chaque microservice possède **sa propre base PostgreSQL**, dont le schéma est versionné par **Flyway**. Les bases
tournent dans Docker Compose (service `postgres`).

## Une base et un compte par service

| Service | Base | Compte | Tables |
|---|---|---|---|
| auth-service | `auth` | `auth` | `users`, `mfa_credentials`, `jetons_reinitialisation`, `evenements_sortants` |
| assujettis-service | `assujettis` | `assujettis` | `assujettis`, `liste_imports`, `depots_constates`, `mises_en_demeure_constatees`, `parametres_legaux`, `evenements_sortants` |
| declaration-service | `declaration` | `declaration` | `declarations`, `biens_immobiliers`, `biens_mobiliers`, `revenus`, `beneficiaires`, `parametres_legaux`, `evenements_sortants` |
| document-service | `document` | `document` | `pieces_justificatives`, `recepisses`, `evenements_sortants` |
| workflow-service | `workflow` | `workflow` | `dossiers`, `etapes_dossier`, `observations`, `parametres_legaux`, `evenements_sortants` |
| notification-service | `notification` | `notification` | `notifications`, `evenements_sortants` |
| audit-service | `audit` | `audit` | `audit_event` |

La gateway, reconciliation-service, reporting-service et scoring-service ne conservent aucune donnée.

- **Un serveur, des bases isolées** : un seul conteneur PostgreSQL 17 (plus léger pour un poste de développement),
  mais chaque service se connecte avec son propre compte, propriétaire de sa seule base. Le droit `CONNECT` est
  retiré à `PUBLIC` : le compte d'un service ne peut pas ouvrir la base d'un autre service. La CI le vérifie.
  Les services ne partagent donc aucune table ; ils échangent par API ou par événements RabbitMQ (`docs/evenements.md`).
- **Création** : au premier démarrage du volume `postgres-data`, `infra/postgres/init/01-bases-par-service.sh`
  crée les bases et les comptes. Il ne crée aucune table.
- **Exposition** : `postgres` n'est joignable que sur le réseau interne `dop-net`. Aucun port n'est publié, et le
  conteneur tourne sous l'utilisateur `postgres` (jamais root).
- **Secrets** : `POSTGRES_PASSWORD` (administration) et un mot de passe par service (`AUTH_DB_PASSWORD`...) dans `.env`,
  jamais dans le dépôt. La CI en tire de nouveaux au hasard à chaque exécution. Voir `docs/secrets-management.md`.
- **Données sensibles** : les champs sensibles sont chiffrés par l'application (AES-256-GCM, S53, S23, S27) avant
  d'arriver en base. PostgreSQL ne voit jamais ces valeurs en clair.

## Migrations Flyway

- Emplacement : `<service>/src/main/resources/db/migration/V<n>__<description>.sql`, appliqués **au démarrage du
  service**, avec son propre compte. L'historique est dans la table `flyway_schema_history` de chaque base.
- `V1__schema_initial.sql` crée le schéma de départ de chaque service.
- **Une migration livrée n'est jamais modifiée** : Flyway contrôle sa somme de contrôle et le service refuse de
  démarrer si elle a changé. Toute évolution passe par un nouveau fichier (`V2__ajout_rappels.sql`...).
- **Hibernate vérifie le schéma** (`spring.jpa.hibernate.ddl-auto=validate`) : si une entité ne correspond plus aux
  tables, le service refuse de démarrer au lieu de corrompre les données.
- **SQL portable** (types standard) : les mêmes migrations servent à PostgreSQL et à H2.
- **Toutes les contraintes sont nommées** (`ck_<table>_<colonne>`, `uk_<table>_<colonne>`, `fk_<table>_<colonne>`) :
  une migration suivante peut les supprimer ou les remplacer par leur nom, de la même façon sous PostgreSQL et H2
  (par exemple pour ajouter une valeur à une liste fermée comme le type de notification).
- **Testées à chaque build** : les tests créent une base H2 en mémoire en mode PostgreSQL, y appliquent les
  migrations puis valident les entités. Le job « Compose up, smoke test » de la CI les applique ensuite sur un vrai
  PostgreSQL 17 et vérifie la version atteinte dans chaque base.

Ajouter une colonne, par exemple :

```sql
-- workflow-service/src/main/resources/db/migration/V2__rappel_echeance.sql
alter table observations add column rappel_envoye_le timestamp(6) with time zone;
```

puis le champ correspondant dans l'entité. Les deux doivent arriver dans la même pull request.

## Exploitation

```bash
docker compose up -d --build                                    # postgres démarre en premier (healthcheck)
docker compose exec postgres psql -U dop_admin -d workflow      # consulter une base
docker compose exec -T postgres pg_dump -U dop_admin -Fc declaration > declaration.dump      # sauvegarde
docker compose exec -T postgres pg_restore -U dop_admin -d declaration --clean < declaration.dump   # restauration
docker compose down -v                                          # TOUT effacer (bases, files RabbitMQ)
```

Les mots de passe de `.env` ne sont lus qu'à la **création** du volume. Pour en changer un ensuite : soit
`ALTER ROLE <compte> PASSWORD '...'` dans psql, puis la même valeur dans `.env` ; soit `docker compose down -v`
(données effacées).

## Lancer un service hors Docker

Un service a besoin de sa base : sans `DB_URL`, il refuse de démarrer. Avec une base PostgreSQL locale :

```bash
DB_URL=jdbc:postgresql://localhost:5432/workflow DB_USER=workflow DB_PASSWORD=... \
  mvn -pl workflow-service spring-boot:run
```

Les tests (`mvn verify`) n'ont besoin d'aucune base : ils utilisent H2 en mémoire, présent uniquement dans les tests
(absent des images Docker).
