# Contrôle d'accès RBAC / ABAC et ses tests (S54 / DODP-68, NF-03)

Ce document décrit qui a droit à quoi sur chaque point d'entrée de la plateforme, et comment la pipeline le prouve à
chaque pull request. Détails par domaine : `docs/securite.md` (S65 confidentialité, S46 et S26 ressort, S64 MFA).

## Principes

- **Authentification** : chaque service vérifie lui-même le JWT émis par auth-service (HS256, signature, émetteur
  `dop-auth-service`, expiration). Le jeton intermédiaire de la double authentification (claim `purpose`) n'ouvre
  aucun service. La gateway ne fait que router et limiter le débit : un appel direct à un service sans jeton valide
  reçoit 401.
- **RBAC** : le claim `role` devient `ROLE_<rôle>`. Chaque point d'entrée porte une règle `@PreAuthorize` explicite
  (méthode ou classe), sauf les étapes de connexion publiques. Un rôle non autorisé reçoit **403**.
- **ABAC**, sur deux attributs portés par le jeton, jamais par la requête :
  - la **propriété** (claim `sub`) : un déclarant n'atteint que ses déclarations, sections, pièces, récépissés,
    dossiers et notifications ;
  - le **ressort** (claim `ressort`, affecté par l'administrateur) : un magistrat n'atteint que les déclarations
    déposées, les pièces et les dossiers de sa juridiction.

## Refus « hors rôle » et « hors ressort »

| Situation | Réponse | Pourquoi |
|---|---|---|
| Sans jeton, jeton expiré, altéré, non signé, d'un autre émetteur, ou jeton MFA intermédiaire | 401 | authentification exigée |
| Rôle non autorisé sur le point d'entrée | 403 (`WWW-Authenticate: ... insufficient_scope`) | RBAC |
| Magistrat **sans ressort** affecté | 403 avec un message explicite | ABAC : il doit demander un ressort à l'administrateur |
| Magistrat d'un **autre ressort**, autre déclarant, brouillon, identifiant inconnu | 404 | ABAC sans divulgation |

Le dernier cas renvoie 404 et non 403 **par choix** : un 403 confirmerait qu'une déclaration ou un dossier existe
sous cet identifiant, ce qui suffit à énumérer les dossiers d'une autre juridiction (OWASP API Security Top 10,
API1 « Broken Object Level Authorization »). Le refus est bien effectif : rien n'est lu, rien n'est modifié, et
l'accès est tracé dans le journal d'audit (S67). Pour revenir à un 403 littéral, il suffit de changer le statut
associé à l'exception « introuvable » dans l'`ApiExceptionHandler` du service.

## Ce que la pipeline vérifie

Chaque service a une classe `MatriceAccesTests` qui déclare sa matrice. L'outil commun `MatriceAcces`
(`dop-commons`, publié en `test-jar`) en tire automatiquement, avec de **vrais jetons signés** et la chaîne de
sécurité réelle du service :

1. **Exhaustivité** : la liste des points d'entrée découverts dans le service doit être exactement celle de la
   matrice. Un point d'entrée ajouté sans y être déclaré fait échouer le build.
2. **Règle explicite** : tout point d'entrée non public porte un `@PreAuthorize`.
3. **401** sans jeton et avec le jeton MFA intermédiaire, sur chaque point d'entrée protégé.
4. **403 de la couche d'autorisation** pour chaque rôle non autorisé, sur chaque point d'entrée. Un refus métier ne
   compte pas : il pourrait masquer une règle absente.
5. **Accès** pour chaque rôle autorisé : ni le 401 ni le 403 de la couche de sécurité.
6. **Magistrat sans ressort : 403** sur chaque point d'entrée lié au ressort.
7. **Jetons altérés : 401** (expiré, autre clé, autre émetteur, `"alg": "none"`).
8. **Points d'entrée internes** (`/interne/**`, S31) : 401 sans identifiants, avec un mauvais mot de passe et avec
   le jeton de chaque rôle ; accès avec le compte de service déclaré (HTTP Basic). Voir `rapprochement.md`.

Ces tests tournent dans `mvn verify` (job « Build and test (Java 21) » de `ci.yml`, et analyse SonarCloud). Le job
publie la matrice observée dans le **résumé de l'exécution** GitHub Actions (section « Matrice des accès
RBAC/ABAC ») et en artefact `matrice-rbac-abac` : chaque cellule donne le code HTTP obtenu.

Les règles ABAC qui demandent des données réelles (un autre ressort, un autre déclarant) sont prouvées par des
tests de bout en bout :

| Règle | Tests |
|---|---|
| Un déclarant n'atteint que ses déclarations et leurs sections | `ConfidentialiteTests.a_declarant_never_reaches_another_declarants_declaration`, `collections_only_list_my_own_declarations` (declaration-service), `another_agent_cannot_see_or_touch_my_*` dans les `*FlowTests` |
| Un déclarant n'atteint que ses pièces et son récépissé | `PiecesFlowTests.a_piece_is_only_reachable_through_its_own_declaration`, `RecepisseFlowTests.only_the_depositor_can_download_it` |
| Un déclarant ne voit que ses dossiers de suivi | `ObservationsFlowTests.the_declarant_sees_only_his_cases_and_never_the_magistrate` |
| Chacun ne lit que ses notifications | `NotificationsFlowTests.each_user_reads_and_marks_only_their_own_notifications` |
| Un agent ne vérifie que sa propre inscription | `ConfidentialiteTests.a_declarant_only_reaches_his_own_verification` (assujettis-service) |
| Magistrat d'un autre ressort : 404 | `ExamenFlowTests.another_jurisdiction_gets_404_and_learns_nothing`, `ExamenPiecesTests.outside_the_jurisdiction_or_for_a_draft_nothing_is_revealed`, `DossiersFlowTests.another_jurisdictions_case_answers_404_everywhere`, `MiseEnDemeureFlowTests.only_a_case_on_notice_of_the_magistrates_jurisdiction_can_be_transmitted`, `TableauDeBordFlowTests` (le tableau de bord du magistrat ne compte que son ressort) |
| Magistrat sans ressort : 403 expliqué | `ExamenFlowTests.a_magistrate_without_jurisdiction_is_refused_with_an_explanation`, `ExamenPiecesTests.a_magistrate_without_jurisdiction_is_told_why_before_any_call_to_declaration_service`, `DossiersFlowTests.a_magistrate_without_jurisdiction_is_told_why`, `TableauDeBordFlowTests` |
| L'administrateur n'a aucun accès au contenu métier (S65) | `ConfidentialiteTests.the_administrator_has_no_access_to_any_declaration_content`, `the_administrator_has_no_access_to_business_lists` |
| L'administrateur n'agit pas sur son propre compte | `ComptesAdminTests`, `RoleManagementTest.adminNePeutPasModifierSonPropreRole`, `ReinitialisationTests.the_admin_cannot_reset_their_own_password_and_others_cannot_reset_at_all` |

## Ajouter un point d'entrée

Dans le `MatriceAccesTests` du service, déclarer sa règle :

```java
m.reserve("POST /dossiers/{id}/observations", MAGISTRAT).ressortExige()
    .corps("{\"texte\":\"Merci de préciser l'origine des fonds.\"}");
m.authentifie("GET /mes-notifications");     // tout utilisateur connecté, sur ses propres données
m.publique("POST /auth/login").corps("{}");  // étape de connexion
m.interne("POST /interne/rapprochements", "reconciliation-service")   // S31 : compte de service seulement
    .corps("{...}");
```

Un corps d'exemple **valide** est nécessaire pour un point d'entrée à corps JSON : la validation (`@Valid`) a lieu
avant `@PreAuthorize`, et un corps invalide donnerait 400 au lieu de 403. L'outil le signale s'il manque.

## Matrice au moment de S54

Chemins internes des services. Via la gateway, document, workflow, notification et audit sont préfixés
(`/document/...`, `/workflow/...`, `/notification/...`, `/audit/...`). « ✓ son ressort » : réservé au magistrat
de la juridiction, 403 sans ressort, 404 pour une autre juridiction. « 401 » sur un chemin `/interne/...` : aucun
jeton d'utilisateur ne l'ouvre, seul le compte de service `reconciliation-service` y entre (S31), et la gateway ne le
route jamais (404). La matrice à jour est celle du résumé de la CI.

### assujettis-service (14 points d'entrée)

| Point d'entrée | DECLARANT | AUTORITE_TUTELLE | MAGISTRAT | ADMIN |
|---|---|---|---|---|
| `POST /assujettis/import` | 403 | ✓ | 403 | 403 |
| `POST /assujettis` | 403 | ✓ | 403 | 403 |
| `GET /assujettis` | 403 | ✓ | 403 | 403 |
| `GET /assujettis/conformite` | 403 | ✓ | 403 | 403 |
| `PATCH /assujettis/{id}/categorie` | 403 | ✓ | 403 | 403 |
| `GET /assujettis/imports` | 403 | ✓ | 403 | 403 |
| `POST /assujettis/imports/{id}/validation` | 403 | ✓ | 403 | 403 |
| `GET /assujettis/referentiels` | 403 | ✓ | 403 | 403 |
| `GET /assujettis/echeances` | 403 | ✓ | 403 | 403 |
| `GET /assujettis/tableau-de-bord` | 403 | ✓ | ✓ son ressort | 403 |
| `GET /assujettis/me/verification` | ✓ | 403 | 403 | 403 |
| `GET /assujettis/parametres-legaux` | ✓ | ✓ | ✓ | ✓ |
| `PUT /assujettis/parametres-legaux/{code}` | 403 | 403 | 403 | ✓ |
| `POST /interne/assujettis/identite` | 401 | 401 | 401 | 401 |

### audit-service (3 points d'entrée)

| Point d'entrée | DECLARANT | AUTORITE_TUTELLE | MAGISTRAT | ADMIN |
|---|---|---|---|---|
| `POST /audit/events` | ✓ | ✓ | ✓ | ✓ |
| `GET /audit/events` | 403 | 403 | 403 | ✓ |
| `GET /audit/events/verify` | 403 | 403 | 403 | ✓ |

### auth-service (18 points d'entrée)

Publics, sans jeton (étapes de connexion, la preuve est dans le corps : mot de passe, jeton intermédiaire et code, lien de réinitialisation) : `POST /auth/register`, `POST /auth/login`, `POST /auth/mot-de-passe/initial`, `POST /auth/mot-de-passe/oubli`, `POST /auth/mot-de-passe/reinitialisation`, `POST /auth/mfa/verify`, `POST /auth/mfa/enrolement`, `POST /auth/mfa/enrolement/activation`.

| Point d'entrée | DECLARANT | AUTORITE_TUTELLE | MAGISTRAT | ADMIN |
|---|---|---|---|---|
| `POST /auth/mfa/setup` | ✓ | ✓ | ✓ | ✓ |
| `POST /auth/mfa/enable` | ✓ | ✓ | ✓ | ✓ |
| `POST /auth/mfa/disable` | ✓ | ✓ | ✓ | ✓ |
| `GET /auth/users` | 403 | 403 | 403 | ✓ |
| `POST /auth/users` | 403 | 403 | 403 | ✓ |
| `PUT /auth/users/{id}/statut` | 403 | 403 | 403 | ✓ |
| `PUT /auth/users/{id}/role` | 403 | 403 | 403 | ✓ |
| `PUT /auth/users/{id}/ressort` | 403 | 403 | 403 | ✓ |
| `PUT /auth/users/{id}/mot-de-passe` | 403 | 403 | 403 | ✓ |
| `DELETE /auth/users/{id}/mfa` | 403 | 403 | 403 | ✓ |

### declaration-service (26 points d'entrée)

| Point d'entrée | DECLARANT | AUTORITE_TUTELLE | MAGISTRAT | ADMIN |
|---|---|---|---|---|
| `POST /declarations` | ✓ | 403 | 403 | 403 |
| `GET /declarations` | ✓ | 403 | 403 | 403 |
| `GET /declarations/historique` | ✓ | 403 | 403 | 403 |
| `GET /declarations/{id}` | ✓ | 403 | 403 | 403 |
| `PATCH /declarations/{id}/brouillon` | ✓ | 403 | 403 | 403 |
| `POST /declarations/{id}/soumission` | ✓ | 403 | 403 | 403 |
| `POST /declarations/{declarationId}/beneficiaires` | ✓ | 403 | 403 | 403 |
| `GET /declarations/{declarationId}/beneficiaires` | ✓ | 403 | 403 | 403 |
| `PUT /declarations/{declarationId}/beneficiaires/{beneficiaireId}` | ✓ | 403 | 403 | 403 |
| `DELETE /declarations/{declarationId}/beneficiaires/{beneficiaireId}` | ✓ | 403 | 403 | 403 |
| `POST /declarations/{declarationId}/biens-immobiliers` | ✓ | 403 | 403 | 403 |
| `GET /declarations/{declarationId}/biens-immobiliers` | ✓ | 403 | 403 | 403 |
| `PUT /declarations/{declarationId}/biens-immobiliers/{bienId}` | ✓ | 403 | 403 | 403 |
| `DELETE /declarations/{declarationId}/biens-immobiliers/{bienId}` | ✓ | 403 | 403 | 403 |
| `POST /declarations/{declarationId}/biens-mobiliers` | ✓ | 403 | 403 | 403 |
| `GET /declarations/{declarationId}/biens-mobiliers` | ✓ | 403 | 403 | 403 |
| `PUT /declarations/{declarationId}/biens-mobiliers/{bienId}` | ✓ | 403 | 403 | 403 |
| `DELETE /declarations/{declarationId}/biens-mobiliers/{bienId}` | ✓ | 403 | 403 | 403 |
| `POST /declarations/{declarationId}/revenus` | ✓ | 403 | 403 | 403 |
| `GET /declarations/{declarationId}/revenus` | ✓ | 403 | 403 | 403 |
| `PUT /declarations/{declarationId}/revenus/{revenuId}` | ✓ | 403 | 403 | 403 |
| `DELETE /declarations/{declarationId}/revenus/{revenuId}` | ✓ | 403 | 403 | 403 |
| `GET /declarations/examen/{id}` | 403 | 403 | ✓ son ressort | 403 |
| `GET /declarations/parametres-legaux` | ✓ | ✓ | ✓ | ✓ |
| `PUT /declarations/parametres-legaux/{code}` | 403 | 403 | 403 | ✓ |
| `GET /interne/declarations/{id}/rapprochement` | 401 | 401 | 401 | 401 |

### document-service (7 points d'entrée)

| Point d'entrée | DECLARANT | AUTORITE_TUTELLE | MAGISTRAT | ADMIN |
|---|---|---|---|---|
| `POST /declarations/{declarationId}/pieces` | ✓ | 403 | 403 | 403 |
| `GET /declarations/{declarationId}/pieces` | ✓ | 403 | 403 | 403 |
| `GET /declarations/{declarationId}/pieces/{pieceId}` | ✓ | 403 | 403 | 403 |
| `DELETE /declarations/{declarationId}/pieces/{pieceId}` | ✓ | 403 | 403 | 403 |
| `GET /declarations/{declarationId}/recepisse` | ✓ | 403 | 403 | 403 |
| `GET /examen/declarations/{declarationId}/pieces` | 403 | 403 | ✓ son ressort | 403 |
| `GET /examen/declarations/{declarationId}/pieces/{pieceId}` | 403 | 403 | ✓ son ressort | 403 |

### notification-service (4 points d'entrée)

| Point d'entrée | DECLARANT | AUTORITE_TUTELLE | MAGISTRAT | ADMIN |
|---|---|---|---|---|
| `GET /mes-notifications` | ✓ | ✓ | ✓ | ✓ |
| `GET /mes-notifications/non-lues` | ✓ | ✓ | ✓ | ✓ |
| `POST /mes-notifications/{id}/lue` | ✓ | ✓ | ✓ | ✓ |
| `POST /mes-notifications/lues` | ✓ | ✓ | ✓ | ✓ |

### workflow-service (15 points d'entrée)

| Point d'entrée | DECLARANT | AUTORITE_TUTELLE | MAGISTRAT | ADMIN |
|---|---|---|---|---|
| `GET /dossiers` | 403 | 403 | ✓ son ressort | 403 |
| `GET /dossiers/{id}` | 403 | 403 | ✓ son ressort | 403 |
| `GET /dossiers/{id}/historique` | 403 | 403 | ✓ son ressort | 403 |
| `POST /dossiers/{id}/examen` | 403 | 403 | ✓ son ressort | 403 |
| `POST /dossiers/{id}/observations` | 403 | 403 | ✓ son ressort | 403 |
| `POST /dossiers/{id}/cloture` | 403 | 403 | ✓ son ressort | 403 |
| `POST /dossiers/{id}/transmission-parquet` | 403 | 403 | ✓ son ressort | 403 |
| `GET /dossiers/{id}/rapprochement` | 403 | 403 | ✓ son ressort | 403 |
| `POST /dossiers/{id}/ecarts/{ecartId}/decision` | 403 | 403 | ✓ son ressort | 403 |
| `POST /interne/rapprochements` | 401 | 401 | 401 | 401 |
| `GET /mes-dossiers` | ✓ | 403 | 403 | 403 |
| `GET /mes-dossiers/{id}` | ✓ | 403 | 403 | 403 |
| `POST /mes-dossiers/{id}/observations/{observationId}/reponse` | ✓ | 403 | 403 | 403 |
| `GET /parametres-legaux` | ✓ | ✓ | ✓ | ✓ |
| `PUT /parametres-legaux/{code}` | 403 | 403 | 403 | ✓ |

S35 : `GET /dossiers?tri=risque` (tri par score de risque) a les droits de `GET /dossiers` ; le score et ses facteurs
(`GET /dossiers/{id}/rapprochement`) ne sont lus que par le magistrat du ressort.

### scoring-service (Python, hors de la matrice Java)

`POST /interne/score` et `GET /interne/modele` (S34, S36) : 401 sans le compte de service `reconciliation-service`
(HTTP Basic), quel que soit le jeton présenté, 503 si son mot de passe n'est pas configuré ; `GET /health` public.
Vérifié par `scoring-service/tests/test_score.py` ; la gateway répond 404 à `/scoring/interne/...`.
