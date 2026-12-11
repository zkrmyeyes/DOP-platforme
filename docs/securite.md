# Securite : decisions, exceptions et procedures

## Outils en place (DevSecOps)
| Controle | Outil | Workflow |
|---|---|---|
| SAST / qualite | SonarCloud (org `zkrmyeyes`, cle `zkrmyeyes_DOP-Platform`) | sonar.yml |
| SCA (dependances) | OWASP Dependency-Check 12.1.0 (echec CVSS >= 9) + Trivy filesystem | security-sca.yml |
| Scan d'images | Trivy 0.71.0 (12 images, echec CRITICAL, `--ignore-unfixed`) | security-sca.yml |
| Secrets | Gitleaks | secrets-scan.yml |
| IaC / Docker | Trivy config | iac-scan.yml |
| DAST + smoke test | Docker Compose + OWASP ZAP | dast.yml |
| Policy as code | OPA / conftest | compliance.yml |

## Corrections appliquees
- Front : nginx 1.30.6-r1 -> 1.30.8-r2 et brotli-libs 1.2.0-r1 -> 1.2.1-r0 (modules nginx inutilises supprimes, nginx reinstalle sans version figee).
- Java : Netty 4.1.141.Final, Tomcat 10.1.62, Spring Cloud 2025.0.3, BouncyCastle bcprov 1.85 (surcharges dans `pom.xml`, a retirer quand Spring Boot les embarquera).
- S61 (annuaire et configuration centralisee) : FreeMarker 2.3.35 (CVE-2026-84939, tableau de bord d'Eureka), HttpClient 5.6.6
  et HttpCore 5.4.4 (CVE-2026-71290), HttpClient 4.5.14 (CVE-2020-13956) ; `netflix-infix` exclu du client Eureka, ce qui retire
  commons-jxpath 1.3 (CVE-2022-41852, sans correctif).

## Risques acceptes (temporaire, revue avant le 2027-03-31)
Spring Framework 6.2.19 et Spring Security 6.5.11 : les correctifs n'existent que dans la ligne 7.0.x (Spring Boot 4) selon Trivy.
Selon la politique de support de Spring, Boot 3.5 / Framework 6.2 ne recoivent plus de correctifs open source depuis juin 2026 (a verifier sur spring.io).
Justification : demonstrateur academique, donnees synthetiques, non expose a Internet.

| CVE | Composant | Outil | Fichier |
|---|---|---|---|
| CVE-2026-47884, 47890, 47892 | spring-webmvc / webflux 6.2.19 | Trivy | `.trivyignore` (`exp:2027-03-31`) |
| CVE-2026-47884, 47890, 47891, 47892, 59313, 59283 | tous les modules `spring-*` 6.2.19 | Dependency-Check | `.github/dependency-check-suppressions.xml` (`until=2027-03-31Z`, packageUrl par famille) |
| CVE-2026-59270 | tous les modules `spring-security-*` 6.5.11 | Dependency-Check | idem |
| CVE-2026-47837 | `spring-cloud-config-server`, `spring-cloud-config-client` et `spring-cloud-starter-config` 4.3.4 (S61) | Dependency-Check | idem (`until=2027-03-31Z`) |
| faux positif : CPE de XStream 1.2.2 | `mxparser` 1.2.2 (S61) | Dependency-Check | idem (`until=2027-06-30Z`) |

**Spring Cloud Config Server 4.3.4 (verifie le 2026-12-10)** : les correctifs 4.3.5 sont reserves au support Enterprise, la ligne
open source corrigee est 5.0.5 (Spring Boot 4).
- CVE-2026-47837 (score 9,8 dans la NVD, « moyenne » pour Spring) vise le point d'entree `/monitor` des webhooks, fourni par
  `spring-cloud-config-monitor` : absent du projet, la faille n'est pas exploitable ici. Le client
  (`spring-cloud-config-client` et `spring-cloud-starter-config`, presents dans chaque service) porte le meme CPE
  produit mais n'a pas de `/monitor` : faux positif. Exception datee pour ces trois jars.
- CVE-2026-47894 (moyenne, ne bloque pas) : avec le backend `native` (le notre), un client authentifie peut lire des fichiers
  hors du dossier de configuration. Attenuation : compte `config` exige (HTTP Basic, `CONFIG_SERVER_PASSWORD`), serveur
  joignable seulement sur `dop-net`, conteneur non root dont le seul secret est ce mot de passe, `config-repo/` monte en
  lecture seule et sans secret. Voir `docs/configuration-centralisee.md`.

**mxparser 1.2.2** : Dependency-Check lui attribue le CPE de XStream 1.2.2 (2006) a cause de son groupId `io.github.x-stream` ;
les CVE listees concernent XStream avant 1.4.18. XStream est en 1.4.21.

**CVE-2026-59270 (verifie le 2026-12-09)** : selon l'avis officiel (https://spring.io/security/cve-2026-59270), le correctif 6.5.12 est
reserve au support Enterprise ; en open source, seulement 7.0.7 / 7.1.1. Maven Central s'arrete a 6.5.11 : pas de montee de version possible.
La faille ne concerne que le serveur LDAP embarque (`UnboundIdContainer`, `spring.ldap.embedded.*`) : **aucune utilisation de LDAP / UnboundID
dans le projet** (recherche dans le code, les `pom.xml` et les `.yml`). Dependency-Check la signale sur tous les jars `spring-security-*`
par correspondance de CPE : faux positif pour notre usage, exception conservee. A refaire si un module LDAP est ajoute.

Les CVE de score < 9 (log4j, jackson, hibernate-validator...) ne bloquent pas : elles restent dans le rapport.

**Ticket a creer** : « Migration Spring Boot 4 / Spring Framework 7 » (chantier : Spring Security, JPA, tests, Spring Cloud), a planifier apres les fonctionnalites.

## Secrets et hygiene
- Secrets GitHub (Actions **et** Dependabot) : `SONAR_TOKEN`, `NVD_API_KEY`.
- Secrets d'execution dans `.env` (non versionne, droits 600) : cles AES-256 de chaque service, secret JWT, mots de passe
  des bases, du broker, de l'annuaire, de la configuration, du compte de service et de l'administrateur. Inventaire
  complet : `docs/secrets-management.md`.
- `.env` est cree par `python3 scripts/generer-env.py` (valeurs aleatoires propres a l'installation, aucune affichee) et
  controle par `--verifier` (variables manquantes, valeurs de DEV de `.env.example`, formats) ; la DAST utilise le meme
  script (S76).
- **Token SonarCloud a regenerer** (expose sur une capture).

## Procedures
- Scanner une image : `MSYS_NO_PATHCONV=1 docker run --rm -v /var/run/docker.sock:/var/run/docker.sock aquasec/trivy:0.71.0 image --severity CRITICAL --ignore-unfixed dop/frontend`
- Arbre de dependances d'un module : `... maven:3.9-eclipse-temurin-21 mvn -B -ntp -pl api-gateway dependency:tree -Dincludes=org.bouncycastle`
- Quand Dependency-Check echoue : lire la liste des jars bloquants (avec CVSS), puis soit corriger la version, soit ajouter une suppression par **famille de paquet**
  (regex sur le packageUrl, version exacte, liste de CVE precise, `until`, `notes`).
- Ne jamais ajouter une exception sans justification ecrite et date de fin.

## Chiffrement en transit (S57 / DODP-71, NF-01)
- **HTTPS uniquement, TLS 1.3 uniquement** sur les deux seuls ports publies : interface (`https://localhost:3000`, nginx)
  et API Gateway (`https://localhost:8443`, profil Spring `tls`). TLS 1.2 et HTTP en clair sont refuses (le frontend
  redirige le HTTP en clair vers HTTPS). nginx relaie `/api` vers la gateway en TLS 1.3 en verifiant son certificat.
- **Entre les services : reseau isole** `dop-net` (`internal`) : ni port publie ni acces a Internet ; seule la gateway
  y entre. Choix et alternatives : ADR-0006 (`docs/decisions/0006-tls-bordure-reseau-isole.md`).
- **Certificats de test** generes au premier demarrage (service `tls-init`, volume `dop-tls`), jamais versionnes ni
  dans une image ; cle de l'autorite detruite apres usage, autorite limitee aux noms de la plateforme.
- Verifie par `TlsTests` (gateway), par les regles Conftest du reseau, et par l'etape « TLS 1.3 » du job DAST.
  Faire confiance a l'autorite, renouvellement, HSTS : `docs/tls.md`.

## Chiffrement des donnees sensibles au repos (S53 / DODP-67)
- Algorithme : **AES-256-GCM** (cle de 32 octets, IV aleatoire de 12 octets par ecriture, tag d'authentification de 128 bits).
- Format en base : `v1:` + Base64(IV || chiffre || tag). Le prefixe de version prepare une future rotation de cle.
- Implementation : `dop-commons/.../crypto/ChiffrementAesGcm` (partagé), utilisé par `declaration-service/.../crypto/ChiffrementDonnees` + convertisseurs JPA `TexteChiffreConverter` et `MontantChiffreConverter`, et par workflow-service (clé distincte `WORKFLOW_ENCRYPTION_KEY`).
- Champs chiffres : `declarations.observations`, `biens_immobiliers.adresse`, `biens_immobiliers.valeur`, `revenus.source`, `revenus.montant_annuel`.
- Cle : variable `DECLARATION_ENCRYPTION_KEY` (32 octets en Base64, `openssl rand -base64 32`), jamais dans le depot.
  Sans cle valide, le service refuse de demarrer. Une cle perdue rend les donnees illisibles : la sauvegarder dans le gestionnaire de secrets de l'equipe.
- Une valeur alteree en base est detectee a la lecture (GCM) ; les messages d'erreur ne contiennent jamais la valeur.
- Limite connue : les colonnes chiffrees ne sont plus filtrables ni triables en SQL (les totaux sont calcules en Java).

## Confidentialité des déclarations (S65 / DODP-79)

Règle (RG-08, art. 12-13 de la loi 54-06) : seul le déclarant accède à ses déclarations. Le magistrat compétent les consulte dans le cadre du contrôle (S26 et S46, filtrage par ressort). L'administrateur gère les comptes et le journal, mais **aucun contenu métier**.

| Rôle | Déclarations (`/declarations/**`) | Listes d'assujettis (`/assujettis/**`) | Journal d'audit (`/audit/events`) |
|---|---|---|---|
| DECLARANT | les siennes uniquement (404 pour une autre) | sa propre vérification (`/me/verification`) | écriture en son nom |
| MAGISTRAT | 403 sur les endpoints du déclarant ; lecture seule des déclarations **déposées de son ressort** (`/declarations/examen/{id}`, S26), 404 sinon | 403 | écriture en son nom |
| AUTORITE_TUTELLE | 403 | import, saisie, listes, échéances | écriture en son nom |
| ADMIN | **403 partout** | **403 partout** (accès retiré par S65) | lecture et vérification de la chaîne |

- Le refus d'un autre déclarant renvoie **404** et non 403 : l'existence d'une déclaration n'est même pas révélée.
- Les tests `ConfidentialiteTests` (declaration-service et assujettis-service) **découvrent automatiquement tous les endpoints** du service et vérifient ces refus. Un endpoint ajouté plus tard est donc couvert sans test supplémentaire. Ils s'exécutent dans la CI à chaque pull request.
- S54 généralise ce contrôle à tous les services : matrice rôle × point d'entrée éprouvée avec de vrais jetons, publiée dans le résumé de la CI. Voir `docs/rbac-abac.md`.
- Chaque accès, refusé ou non, est tracé dans le journal d'audit avec l'IP d'origine (S67, voir `docs/evenements.md`).

## Pièces justificatives (S22 / DODP-32, S23 / DODP-33)

- **Types acceptés** : PDF, PNG et JPEG, reconnus par leur **signature** (premiers octets) et non par l'extension ou le type annoncé par le navigateur. Un exécutable renommé `facture.pdf` est refusé (415).
- **Taille** : 5 Mo maximum par fichier (`dop.document.taille-max`, 413 au-delà) et 20 pièces par déclaration. Un envoi qui contient un seul fichier refusé est rejeté en entier. nginx accepte 25 Mo par requête.
- **Chiffrement au repos** : AES-256-GCM, avec une clé `DOCUMENT_ENCRYPTION_KEY` propre à document-service. Le contenu **et le nom d'origine** sont chiffrés. Chaque chiffré est lié à sa pièce (AAD `piece:<uuid>`) : un contenu recopié sur une autre fiche ne se déchiffre pas. Un fichier altéré en base n'est jamais servi (contrôle d'intégrité GCM, erreur journalisée « ALERTE INTÉGRITÉ »).
- **Déchiffrement uniquement via un accès autorisé** : à chaque requête, document-service demande à declaration-service, avec le jeton de l'utilisateur, si la déclaration lui est accessible. Il relaie aussi l'IP du client pour le journal. Il ne déchiffre qu'après cette vérification. Après le dépôt de la déclaration (S20), plus aucun ajout ni suppression n'est possible (409).
- Téléchargement en `Content-Disposition: attachment`, avec `Cache-Control: no-store` et `X-Content-Type-Options: nosniff`.
- Défense en profondeur : chaque pièce reste liée à son **déposant** (e-mail du JWT au dépôt). Même si un identifiant de déclaration était réutilisé (base de declaration-service restaurée ou réinitialisée seule), un autre agent ne verrait ni ne supprimerait les pièces.

## Récépissé PDF signé (S24 / DODP-34)

- **Quand** : dès le dépôt, declaration-service annonce `declaration.soumise` sur RabbitMQ (table d'envoi, même transaction) et document-service génère le récépissé. S'il n'est pas encore arrivé, le premier téléchargement le génère. Dans les deux cas, **un seul récépissé par dépôt** (contrainte d'unicité), ensuite toujours le même fichier.
- **Contenu** : numéro unique de récépissé (`REC-2026-7K3M9Q2XHD`, 50 bits aléatoires, unicité garantie en base), numéro de dépôt, nature, année de référence, déclarant, **date et heure du dépôt et de l'établissement** (heure du Maroc, fuseau `Africa/Casablanca`), mention « démonstrateur académique ». Aucun contenu métier de la déclaration.
- **Signature électronique** : PAdES (`ETSI.CAdES.detached`), SHA-256 avec RSA 3072, attribut signé `signing-certificate-v2`, heure de signature dans le PDF (`/M`). La signature couvre **tout le fichier** : un seul octet modifié l'invalide (tests `GenerateurRecepisseTest`, vérifiable avec `pdfsig` ou Adobe Reader). L'empreinte SHA-256 du certificat est imprimée sur le récépissé et journalisée au démarrage.
- **Certificat** : par défaut, auto-signé et **éphémère** (généré à chaque démarrage, acceptable pour le démonstrateur). Pour un certificat stable : `scripts/generer-certificat-recepisse.sh` écrit `RECEPISSE_KEYSTORE_BASE64` et `RECEPISSE_KEYSTORE_PASSWORD` dans `.env` (jamais versionné). En production : certificat délivré par une autorité de certification reconnue et horodatage qualifié RFC 3161 (PAdES B-T), non disponibles ici.
- **Accès** : téléchargement par le déclarant uniquement (`GET /document/declarations/{id}/recepisse`), après vérification par declaration-service avec son jeton ; 409 tant que la déclaration est un brouillon. Le PDF est chiffré au repos (AES-256-GCM, AAD `recepisse:<numéro>`) et servi avec `Cache-Control: no-store`. Chaque téléchargement est journalisé (S67).

## Dossiers de suivi, espace magistrat et espace déclarant (S25 à S30, S72)

- **Affectation** : chaque dépôt ouvre un dossier dans workflow-service, affecté à la juridiction de l'agent (`ressort` figé au dépôt depuis sa liste validée, S70). Une annonce sans ressort valide part en DLQ : aucun dossier sans juridiction.
- **ABAC par ressort** : le magistrat ne voit que les dossiers et les déclarations **déposées** de son ressort (claim `ressort` du JWT, attribué par l'administrateur). Pour un autre ressort, un brouillon ou un identifiant inconnu : **404**, l'existence n'est pas révélée. Sans ressort affecté : 403 avec un message explicite. Testé dans `DossiersFlowTests` (workflow-service) et `ExamenFlowTests` (declaration-service).
- **Lecture seule** côté déclarations : le magistrat lit la déclaration complète (sections déchiffrées) mais ne peut rien y modifier (403 sur les endpoints du déclarant).
- **Jeton MFA intermédiaire refusé** : workflow-service rejette tout jeton portant le claim `purpose` (jeton émis après le mot de passe seul, avant le code TOTP).
- **Intégrité du cycle** : transitions contrôlées (409 sinon), un dossier clôturé ou transmis au parquet n'est plus modifiable, verrou optimiste (`@Version`) si deux magistrats agissent en même temps. Chaque changement de statut est historisé (qui, quand) et chaque accès est journalisé avec l'IP (actions `EXAMEN`, `CLOTURE`, `TRANSMISSION_PARQUET`...).
- **Mise en demeure automatique** (S29) : la tâche planifiée n'agit que sur des observations restées sans réponse après leur échéance, une seule fois par dossier, chacune dans sa propre transaction (une réponse du déclarant au même moment l'emporte grâce au verrou optimiste). Elle est historisée et journalisée dans l'audit avec l'acteur `systeme`. La transmission au parquet (S72) n'est possible qu'après la date limite de régularisation, par un magistrat du ressort.
- **Espace déclarant** (`/mes-dossiers`) : le déclarant ne voit que les dossiers de ses déclarations (404 sinon), lit les observations et y répond une fois. Il ne voit ni l'identité des magistrats ni la conclusion interne de clôture. L'annonce `dossier.observation.emise` ne transporte aucun texte.
- **Chiffrement** : motifs de clôture et de transmission au parquet, observations et réponses chiffrés au repos (AES-256-GCM, clé `WORKFLOW_ENCRYPTION_KEY` propre à workflow-service). Détails dans `docs/workflow.md`.

## Rapprochement avec les administrations et appels entre services (S31 à S33)

- **Comptes de service** : les points d'entrée `/interne/**` (identité de l'agent, contenu d'une déclaration déposée,
  remise du résultat) ont leur propre chaîne Spring Security (`dop-commons`, `AppelsInternesAutoConfiguration`,
  activée par `dop.interne.actif`) : HTTP Basic, rôle `SERVICE`, sans session ni CSRF (aucun navigateur, identifiants
  exigés à chaque requête). Mot de passe `RECONCILIATION_SERVICE_PASSWORD` (`.env`, 16 à 72 caractères, haché en
  BCrypt au démarrage) ; un service appelé à qui il manque refuse de démarrer. Aucun jeton d'utilisateur, même
  administrateur, n'ouvre ces chemins (401, vérifié par les `MatriceAccesTests`).
- **Jamais exposés** : la gateway répond 404 à tout chemin dont un segment vaut `interne` (casse, encodage `%69` et
  paramètres de chemin `;x=1` compris : `CheminsInternesFilter`), avant tout routage ; le réseau `dop-net` est isolé (S57).
- **Minimisation** : l'identité est demandée par l'adresse du compte dans le corps de la requête (jamais dans une URL ni
  un journal) ; reconciliation-service ne conserve rien et ne journalise que le numéro de dépôt et le nombre d'écarts.
  L'annonce `rapprochement.ecarts-detectes` ne transporte aucun contenu.
- **Chiffrement** : références et détails des écarts, motifs des décisions chiffrés au repos dans workflow-service
  (AES-256-GCM, `WORKFLOW_ENCRYPTION_KEY`).
- **ABAC et traçabilité** : consultation et qualification réservées au magistrat du ressort (404 sinon) ; chaque
  décision (faux positif ou confirmé, motif, magistrat, date) est gardée et historisée, chaque appel journalisé
  (actions `RAPPROCHEMENT`, `DECISION_ECART`). Voir `docs/rapprochement.md` et l'ADR 0008.

## Score de risque (S34 à S36)

- **Données minimales** : `scoring-service` ne reçoit que sept indicateurs chiffrés (nombres d'écarts, rapports
  patrimoine sur revenus, dépôt hors délai) ; un champ en plus, comme un CIN ou un nom, est refusé (422). Les totaux
  de la déclaration précédente restent entre declaration-service et reconciliation-service, jamais son détail.
- **Point d'entrée interne** : `POST /interne/score` exige le compte de service (HTTP Basic, comparaison en temps
  constant) ; sans mot de passe valide dans l'environnement, scoring-service répond 503 plutôt que de s'ouvrir. Pas
  de documentation interactive ; la gateway répond 404 à `/scoring/interne/...` (vérifié par le test de fumée).
- **Au repos** : score et niveau en clair dans workflow-service (tri des dossiers), facteurs chiffrés (AES-256-GCM) ;
  facteur inconnu, en double ou score hors de 0 à 100 refusés (400). Le score n'apparaît ni dans les notifications ni
  dans les journaux ; il est visible des seuls magistrats du ressort (ABAC, comme le dossier).
- **Chaîne d'approvisionnement** : dépendances Python verrouillées avec leurs empreintes SHA-256 (`requirements.txt`,
  généré par pip-compile depuis `requirements.in`) et installées en roues binaires seulement
  (`--require-hashes --only-binary=:all:`, aucun script d'installation exécuté), suivies par Dependabot et Trivy ;
  pas de modèle sérialisé (pickle) à désérialiser : le modèle est réentraîné au démarrage, identique à graine fixe.
  Outils de test hors de l'image (`requirements-dev.txt`).
- **Usage** : aide à ordonner les contrôles, jamais une décision ; l'interface le rappelle à côté de chaque score.
  Voir `docs/score-risque.md` et l'ADR 0009.

## Paramètres légaux (S73)

- **Modification réservée à l'administrateur** (`PUT .../parametres-legaux/{code}`, rôle `ADMIN`, 403 sinon) ; lecture pour tout utilisateur connecté, car ce sont les délais de la loi. L'auteur d'une modification n'est pas exposé par l'API.
- **Bornes contrôlées** côté serveur (ex. : 0 à 365 jours) : une valeur hors bornes, d'un mauvais type ou un code inconnu est refusé (400, 404). Verrou optimiste si deux administrateurs modifient le même délai (409).
- **Traçabilité** : chaque modification, et chaque tentative refusée, est journalisée dans l'audit (action `PARAMETRE_LEGAL`, ancienne et nouvelle valeur, IP). Les échéances déjà fixées ne changent pas rétroactivement. Détails dans `docs/parametres-legaux.md`.

## Double authentification obligatoire (S64 / DODP-78, NF-02)

Les **magistrats** et les **administrateurs** ne peuvent pas se connecter sans second facteur (TOTP, application d'authentification). Le MFA reste **facultatif** pour le déclarant (et l'autorité de tutelle). La liste des rôles concernés est réglée par `dop.mfa.roles-obligatoires` (auth-service, `MAGISTRAT,ADMIN` par défaut ; un rôle inconnu empêche le démarrage).

| Situation à la connexion (`POST /auth/login`) | Réponse |
|---|---|
| MFA actif (tout rôle) | `mfaRequired: true` + `mfaToken` (défi, 5 min) à échanger avec le code contre le jeton d'accès (`POST /auth/mfa/verify`) |
| Rôle à MFA obligatoire, MFA pas encore activé (1re connexion, ou après réinitialisation) | `mfaSetupRequired: true` + `mfaToken` (jeton d'enrôlement, 10 min), **aucun jeton d'accès** |
| Autre rôle sans MFA | jeton d'accès (`accessToken`) |

Activation forcée à la première connexion :
1. `POST /auth/mfa/enrolement` `{ "mfaToken": "<jeton d'enrôlement>" }` : renvoie le secret et l'URI `otpauth://` à afficher en QR code.
2. `POST /auth/mfa/enrolement/activation` `{ "mfaToken": "<jeton d'enrôlement>", "code": "123456" }` : le premier code valide active le MFA et **termine la connexion** (jeton d'accès). Ensuite, chaque connexion passe par le défi MFA.

Garde-fous :
- Les jetons intermédiaires (défi MFA et enrôlement, claim `purpose`) ne donnent accès à **aucun** service : auth-service, declaration-service, assujettis-service, document-service, workflow-service et audit-service les refusent (401). Un jeton d'enrôlement ne sert pas au défi MFA, et inversement.
- Le mot de passe seul en HTTP Basic est refusé pour ces rôles, même avant l'enrôlement.
- `POST /auth/mfa/disable` est refusé (409) pour ces rôles. Après activation, le jeton d'enrôlement ne permet plus ni nouveau secret ni nouvelle activation (409).
- Appareil perdu : un administrateur appelle `DELETE /auth/users/{id}/mfa` (204). L'utilisateur se réenrôle à sa connexion suivante. Un administrateur ne peut pas réinitialiser son propre MFA (409) : un jeton d'administrateur volé ne suffit pas à retirer le second facteur de ce compte.
- Codes : fenêtre de ±1 pas de 30 s, rejeu refusé, verrouillage de 15 min après 5 échecs. Secret chiffré en base (AES-GCM, `MFA_ENCRYPTION_KEY`).

Risque résiduel : la première activation fait confiance à la personne qui connaît le mot de passe (« trust on first use »). Le compte administrateur initial (`DOP_ADMIN_*`) doit donc s'enrôler dès le déploiement, et l'attribution du rôle MAGISTRAT doit être suivie de la première connexion de l'intéressé.

## Comptes gérés par l'administrateur (S48 / DODP-62)

- **Création** (`POST /auth/users`, ADMIN) : e-mail, rôle, et ressort pour un magistrat (exigé pour lui, refusé pour les autres rôles). La réponse contient un **mot de passe provisoire** aléatoire (16 caractères, environ 92 bits), renvoyé **une seule fois** : il n'est stocké que haché (BCrypt) et jamais journalisé. L'administrateur le transmet à l'intéressé par un canal sûr.
- **Première connexion** : le mot de passe provisoire ne donne qu'un jeton intermédiaire (`passwordChangeRequired`, claim `purpose: mot-de-passe`, 10 min), refusé par tous les services comme les autres jetons intermédiaires. `POST /auth/mot-de-passe/initial` `{ "mfaToken", "nouveauMotDePasse" }` fixe le mot de passe définitif (8 à 72 caractères, différent du provisoire), puis la connexion continue : défi ou enrôlement MFA (S64) selon le rôle, sinon jeton d'accès. Le mot de passe provisoire seul en HTTP Basic est refusé.
- **Désactivation / réactivation** (`PUT /auth/users/{id}/statut` `{ "actif": false }`) : la connexion d'un compte désactivé répond comme des identifiants invalides (401, rien n'est révélé), y compris entre le mot de passe et le code MFA. Les jetons déjà délivrés restent valables jusqu'à leur expiration (15 minutes au plus). Un administrateur ne désactive pas son propre compte (409).
- **Liste des comptes** (`GET /auth/users`) : rôle, ressort, actif, mot de passe provisoire en attente, MFA activé. L'administrateur n'a toujours **aucun accès au contenu métier** (déclarations, listes d'assujettis, dossiers : 403, S65) ; il consulte le journal d'audit (`GET /audit/events`, vérification de la chaîne `GET /audit/events/verify`).

## Désactivation et réinitialisation des comptes (S68 / DODP-82, FR-04)

- **Compte désactivé** (`PUT /auth/users/{id}/statut {"actif": false}`) : connexion refusée avec la même réponse qu'un mot de passe faux, aucun lien de réinitialisation envoyé. Les jetons déjà émis restent valables jusqu'à leur expiration (15 min au plus).
- **Mot de passe oublié** : `POST /auth/mot-de-passe/oubli {"email"}` répond toujours `202`, que le compte existe ou non (pas d'énumération). Pour un compte actif, auth-service tire un jeton aléatoire de 256 bits, n'en garde que l'empreinte SHA-256, et l'annonce (`compte.reinitialisation.demandee`) à notification-service qui envoie le lien par courriel. Le lien est valable **30 minutes**, une seule fois ; une nouvelle demande annule les liens précédents ; une seule demande par compte toutes les 2 minutes.
- `POST /auth/mot-de-passe/reinitialisation {"jeton", "nouveauMotDePasse"}` : `204`, ou `400` (« lien invalide ou expiré ») pour un jeton inconnu, expiré ou déjà utilisé. Le nouveau mot de passe doit différer de l'ancien. Le MFA est conservé.
- Le jeton est placé après le `#` du lien (`/#/reinitialisation?jeton=...`) : le navigateur ne l'envoie jamais au serveur, il n'apparaît donc dans aucun journal d'accès. Il n'est jamais journalisé par les services.
- **Réinitialisation par l'administrateur** (`PUT /auth/users/{id}/mot-de-passe`, jamais sur son propre compte) : nouveau mot de passe provisoire montré une seule fois, à changer à la connexion suivante. Un mot de passe provisoire (création S48 ou réinitialisation) **expire après 72 heures** (`dop.comptes.provisoire-duree-heures`).
- **Traçabilité** : auth-service journalise dans l'audit chaque action sur les comptes (`/auth/users/**`, `/auth/mot-de-passe/**`) : `CREATION`, `ROLE_COMPTE`, `RESSORT_COMPTE`, `STATUT_COMPTE`, `REINITIALISATION_MFA`, `REINITIALISATION_MOT_DE_PASSE`, `MOT_DE_PASSE_OUBLIE`, `CHANGEMENT_MOT_DE_PASSE`, avec l'auteur, l'IP, le résultat et l'identifiant du compte visé (jamais d'adresse ni de secret).
- Limite du démonstrateur : sans SMTP (`SMTP_ACTIF=false`, par défaut), le courriel n'est pas envoyé ; utiliser la réinitialisation par l'administrateur, ou un SMTP de test (Mailpit) avec `SMTP_ACTIF=true`, `SMTP_HOST` et `DOP_URL_FRONTEND`.
