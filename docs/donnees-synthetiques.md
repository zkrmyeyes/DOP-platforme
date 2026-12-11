# Données synthétiques (S63)

`scripts/donnees-synthetiques.py` remplit une plateforme démarrée avec un jeu de données de démonstration et de
test : liste des assujettis, comptes, déclarations initiales et dossiers de suivi à différentes étapes du contrôle.
Toutes les données sont inventées. Le script ne demande que Python 3.10 ou plus récent (bibliothèque standard).

## Ce qui est créé

| Élément | Contenu | Règles appliquées |
|---|---|---|
| Autorité de tutelle | `tutelle@dop-demo.test` | compte créé par l'administrateur, mot de passe provisoire changé à la 1re connexion (S48) |
| Magistrats | `magistrat.<ressort>@dop-demo.test`, un par ressort présent dans la liste | idem, et double authentification activée à la 1re connexion (S64) |
| Liste des assujettis | `--assujettis` agents (40 par défaut) : CIN, nom, prénom, courriel, fonction, organisme, date d'entrée en fonction (20 jours à 2 ans et demi), catégorie, ressort | import CSV puis validation par l'autorité de tutelle (S11, S69, S70) ; échéances calculées par le service (S13) |
| Déclarants | 90 % des agents ont un compte ; les autres restent « en attente » ou « en retard » au tableau de bord | inscription, connexion |
| Déclarations initiales | 20 % en brouillon, 60 % déposées : année de référence, revenus (au moins un), biens immobiliers et mobiliers, conjoint et enfants mineurs | complétude, verrou de version, attestation sur l'honneur, liste validée (S17, S19, S70) ; numéro de dépôt et récépissé |
| Dossiers de suivi | ouverts par workflow-service à chaque dépôt (RabbitMQ), puis laissés ouverts (30 %), en examen (20 %), avec une observation en attente (20 %), avec la réponse du déclarant (15 %) ou clôturés (15 %) | transitions du contrôle et ressort du magistrat (S25 à S30) |
| Témoins du rapprochement (`--temoins`) | 6 agents du ressort CRC_RABAT, déclaration déposée, dossier laissé ouvert : 0, 1, 1, 1, 1 et 3 écarts attendus avec les données simulées de la DGI, de l'ANCFCC et de la NARSA (dont un homonyme) | rapprochement par reconciliation-service (S31) : le script attend chaque résultat et s'arrête en erreur si un nombre d'écarts diffère, si un score de risque manque, ou si le témoin aux 3 écarts n'a pas le score le plus élevé et le témoin sans écart le plus faible (S34) ; détail dans `rapprochement.md` et `score-risque.md` |

Le tirage au sort dépend de `--graine` : la même graine redonne les mêmes personnes, avec la même situation.
Les mises en demeure et transmissions au parquet ne sont pas générées : elles supposent un délai de réponse de
60 jours écoulé (S29, S72).

Tout passe par l'API de la gateway, comme le ferait le frontend : validations, chiffrement des déclarations,
événements RabbitMQ (notifications, journal d'audit, récépissés), contrôle des rôles et du ressort. Rien n'est
écrit directement en base.

## Aucune donnée réelle

- Noms et prénoms : combinaisons tirées au hasard dans de courtes listes de prénoms et de noms courants, sans lien
  avec une personne.
- CIN : préfixe `ZZ`, puis deux chiffres de la graine et un numéro d'ordre (`ZZ630001`, `ZZ630002`…), au format
  accepté par le service (S11). Les témoins du rapprochement ont un chiffre de moins (`ZZ90001` à `ZZ90006`) : aucune
  graine ne peut tirer leur CIN, qui figure dans les fiches simulées des administrations.
- Courriels : domaine `dop-demo.test`. Le domaine de premier niveau `.test` est réservé aux tests (RFC 2606 et
  RFC 6761) : aucun message ne peut atteindre une vraie boîte, même si l'envoi SMTP est activé.
- Organismes, adresses et montants : « Ministère de démonstration 3 », « Lot 112, lotissement Démo 1, Fès »,
  montants tirés au hasard.

Le script refuse de toucher à un compte qui n'est pas en `@dop-demo.test`, et de charger une plateforme qui n'est
pas locale (`localhost`, `*.localhost`, `*.test`, adresse de bouclage) sans `--autoriser-hote-distant`. Il ne doit
jamais viser la production.

## Chargement

1. Démarrer la plateforme et attendre qu'elle soit prête :

   ```bash
   docker compose up -d --build --wait
   ```

2. Charger les données (environ une minute pour 40 agents) :

   ```bash
   scripts/tls-ca.sh                                     # une fois : autorité de test -> infra/tls/ca.crt (S57)
   python3 scripts/donnees-synthetiques.py --env-file .env
   ```

   Le script lit seulement `DOP_ADMIN_EMAIL` et `DOP_ADMIN_PASSWORD` dans `.env` (les variables d'environnement
   du même nom l'emportent). Il ne lit aucune autre valeur et n'exécute rien de ce fichier. Il parle à la gateway en
   HTTPS (TLS 1.3) et vérifie son certificat avec l'autorité de test (`DOP_CA`, sinon `infra/tls/ca.crt`).

3. Se connecter sur https://localhost:3000 avec un compte du fichier de sortie (voir plus bas).

Sortie avec la graine par défaut (les mêmes nombres à chaque premier chargement) :

```
OK   - administrateur connecté (admin@dop.local)
OK   - comptes de démonstration : 1 autorité de tutelle, 5 magistrat(s)
OK   - liste 2 validée : 40 agent(s) créé(s), 0 mis à jour
OK   - 38 déclarant(s), 35 déclaration(s) initiale(s), dont 29 déposée(s)
OK   - dossiers de suivi : 3 CLOTURE, 8 EN_EXAMEN, 6 OBSERVATION_EMISE, 9 OUVERT, 3 REPONSE_RECUE
OK   - comptes de démonstration écrits dans /home/moi/.local/state/dop-demo/comptes.md (lisible par vous seul)
Fin  - 545 requêtes en 70 s
```

### Double authentification de l'administrateur

À la première connexion, l'administrateur doit activer la double authentification (S64). Le script le fait et
garde le secret TOTP dans `~/.local/state/dop-smoke/<e-mail>.totp` (droits 600), le même fichier que
`scripts/smoke-test.sh`. Si l'administrateur a déjà activé la double authentification sur un téléphone, donner son
secret dans `DOP_ADMIN_TOTP_SECRET` (variable d'environnement, jamais versionnée).

### Options

| Option | Défaut | Rôle |
|---|---|---|
| `--api` | `https://localhost:8443` | adresse de la gateway |
| `--assujettis` | 40 | nombre d'agents, de 1 à 2000 |
| `--graine` | 2026 | même graine, mêmes personnes ; deux graines qui diffèrent d'un multiple de 100 donnent les mêmes CIN |
| `--env-file` | aucun | fichier `.env` où lire `DOP_ADMIN_EMAIL` et `DOP_ADMIN_PASSWORD` |
| `--sortie` | `~/.local/state/dop-demo/comptes.md` | fichier des comptes créés |
| `--debit` | 8 | requêtes par seconde ; la gateway en accepte 10 par adresse IP (rate limiting) |
| `--attente-dossiers` | 90 | secondes d'attente des dossiers ouverts par RabbitMQ, puis des rapprochements des témoins |
| `--temoins` | non | ajouter les 6 témoins du rapprochement (S31) et vérifier le nombre d'écarts et le score de risque de chacun (S34) |
| `--cacert` | `$DOP_CA`, sinon `infra/tls/ca.crt` | autorité de test qui a signé le certificat de la gateway locale (`scripts/tls-ca.sh`, `docs/tls.md`) |
| `--autoriser-hote-distant` | non | charger une plateforme de recette distante |

### Comptes créés

Le fichier de sortie (Markdown, hors du dépôt Git, droits 600 dans un dossier en 700) donne, pour l'autorité de
tutelle et chaque magistrat, l'adresse, le mot de passe et le secret TOTP à saisir dans une application
d'authentification. Il donne aussi le mot de passe commun des déclarants et, pour chacun, son ressort et l'état de
sa déclaration : par exemple un déclarant dont le dossier a une observation en attente, pour montrer la réponse.
Avec `--temoins`, une section liste les témoins (adresse, CIN, écarts attendus et leur nature) : se connecter comme
magistrat de CRC_RABAT, trier les dossiers par risque (S35), ouvrir l'examen du dossier d'un témoin, lire son score et
ses facteurs (S34, S36), puis qualifier ses écarts (S32, S33).
Le script n'affiche jamais de mot de passe, de secret ni de jeton dans le terminal (les journaux de la CI sont
publics).

## Relancer, réinitialiser

- Relancer avec la même graine met la liste à jour (« 0 agent(s) créé(s), 40 mis à jour ») et ne crée rien en
  double : les comptes existants reçoivent un nouveau mot de passe (réinitialisation par l'administrateur, S68 ;
  double authentification à refaire pour les magistrats), une déclaration déjà créée est reprise là où elle
  en était, et un dossier déjà traité garde son état. Une exécution interrompue se termine donc en relançant la
  même commande. Le fichier de sortie est réécrit avec les nouveaux mots de passe.
- Une autre graine ajoute d'autres personnes à côté des premières.
- Repartir de zéro efface **toutes** les données de la plateforme (volumes Docker), pas seulement celles du script :

  ```bash
  docker compose down -v && docker compose up -d --wait
  ```

## Contrôles

- `scripts/tests/test_donnees_synthetiques.py` (job « Test des scripts (Python 3.12) » de `ci.yml`) : codes TOTP
  conformes aux vecteurs du RFC 6238, personnes et CIN reproductibles et fictifs, format CSV de l'import, refus des
  plateformes distantes, lecture du seul compte administrateur dans `.env`, nouvelles tentatives (429, 503) sans
  insister sur un verrouillage, puis chargement complet et relance contre une fausse plateforme qui applique les
  règles des services (mot de passe provisoire, MFA et rejeu des codes, liste validée, complétude, transitions des
  dossiers) ; avec `--temoins`, rapprochement calculé à partir des fiches simulées de reconciliation-service (règles
  de comparaison simplifiées), et arrêt en erreur sur un nombre d'écarts inattendu, un score de risque absent ou des
  scores mal ordonnés.
- `dast.yml`, étape « Données synthétiques - chargement par l'API, rapprochement et score des témoins, puis relance
  (S63, S31, S34) » : chargement de 12 agents et des 6 témoins sur la vraie plateforme lancée par Docker Compose,
  rapprochement de chaque témoin par reconciliation-service (7 écarts attendus) et score par scoring-service, puis
  relance avec la même graine ; l'étape suivante
  vérifie que tous les événements produits ont été consommés, sans lettre morte.

```bash
python3 -m unittest discover -s scripts/tests -v
```
