# Guide de déploiement pas à pas (S76, livrable 4)

Pour un membre de l'équipe ou un évaluateur qui installe la plateforme sur son poste **sans connaître le code**.
Chaque étape donne la commande, le résultat attendu et quoi faire s'il diffère. Comptez 30 à 45 minutes la première
fois, dont 10 à 20 minutes de construction des images (selon la connexion).

> Démonstrateur académique : données synthétiques uniquement, jamais de données réelles. Le guide décrit la version
> de la branche où vous le lisez : `develop` porte la dernière version intégrée, `main` la reçoit par une pull request
> relue (règles du [README](../README.md#règles-de-contribution-et-quality-gates-s55)).

À la fin, vous avez :

- l'interface sur https://localhost:3000 et l'API sur https://localhost:8443, en HTTPS (TLS 1.3) uniquement ;
- 18 conteneurs : 13 services, l'interface, PostgreSQL, RabbitMQ, Redis et une tâche qui crée les certificats ;
- un compte administrateur protégé par la double authentification et, si vous le souhaitez, un jeu de données de
  démonstration.

Architecture et sécurité : [architecture.md](architecture.md). La CI exécute les mêmes commandes à chaque pull request
(job « Compose up, smoke test, infra check, ZAP » de `.github/workflows/dast.yml`) : étapes 2, 3, 4, 5 et 7.

## Sommaire

0. [Prérequis](#0-prérequis)
1. [Récupérer le code](#1-récupérer-le-code)
2. [Créer le fichier .env](#2-créer-le-fichier-env)
3. [Construire et démarrer](#3-construire-et-démarrer)
4. [Faire confiance à l'autorité de test](#4-faire-confiance-à-lautorité-de-test)
5. [Vérifier la plateforme](#5-vérifier-la-plateforme)
6. [Première connexion de l'administrateur](#6-première-connexion-de-ladministrateur)
7. [Charger les données de démonstration](#7-charger-les-données-de-démonstration)
8. [Exploiter : arrêter, mettre à jour, réinitialiser](#8-exploiter--arrêter-mettre-à-jour-réinitialiser)
9. [Dépannage](#9-dépannage)
10. [Validation du guide](#10-validation-du-guide)

## 0. Prérequis

| Élément | Attendu | Vérifier |
|---|---|---|
| Docker avec Compose v2 | Docker Desktop à jour (Windows, macOS) ou Docker Engine et le greffon Compose (Linux) | `docker compose version` |
| Mémoire pour Docker | 8 Go au moins : dix JVM Spring Boot, PostgreSQL, RabbitMQ | Docker Desktop : *Settings > Resources* |
| Disque | 15 Go libres (images et volumes) | |
| Git | 2.x | `git --version` |
| Python | 3.10 ou plus, pour les scripts (3.12 conseillé) | `python3 --version` |
| Ports | 3000 et 8443 libres sur la machine | étape 3 |
| Internet | Docker Hub, Maven Central, npm et PyPI pendant la première construction | |
| Shell | bash : Linux, macOS ; sous Windows, WSL (conseillé) ou Git Bash | |

Ni JDK, ni Maven, ni Node.js ne sont nécessaires : tout est compilé dans les images (constructions en plusieurs étapes).

**Windows.**

- Lancez les commandes dans WSL ou dans Git Bash, pas dans `cmd`. Sous Git Bash, remplacez `python3` par `py -3`
  (ou `python`) si `python3` n'existe pas.
- Le test de fumée (étape 5) appelle `python3` lui-même : lancez-le dans WSL, ou passez à l'étape 6.
- Les fins de ligne sont gérées par `.gitattributes` : n'activez pas de conversion à la main.

## 1. Récupérer le code

```bash
git clone https://github.com/zkrmyeyes/DOP-platforme.git
cd DOP-platforme
git switch develop       # ou main, une fois la version livrée sur main
```

Résultat attendu : un dossier `DOP-platforme` qui contient `docker-compose.yml`, `.env.example` et
`scripts/generer-env.py` (absent : la branche est plus ancienne que ce guide, prenez `develop`). Toutes les commandes
suivantes se lancent depuis ce dossier.

## 2. Créer le fichier .env

Le fichier `.env` contient les secrets de **votre** installation : clés de chiffrement AES-256, secret de signature
des jetons, mots de passe des bases, du broker, des comptes de service et du compte administrateur. Il n'est jamais
versionné (`.gitignore`), ni envoyé, ni affiché.

```bash
python3 scripts/generer-env.py
python3 scripts/generer-env.py --verifier
```

Résultat attendu :

```
.env créé (droits 600) : 18 secrets tirés au hasard, 7 valeurs reprises de .env.example. Aucune valeur n'est affichée.
...
OK : .env complet (25 variables de .env.example), aucune valeur de DEV, formats valides.
```

- Le mot de passe de l'administrateur est à la ligne `DOP_ADMIN_PASSWORD` de `.env` (ouvrez le fichier dans votre
  éditeur) ; l'adresse est `DOP_ADMIN_EMAIL` (`admin@dop.local`). Ne copiez jamais ces valeurs dans un ticket, une
  capture ou une discussion.
- **Vous avez déjà un `.env`** (installation précédente) : le script refuse de l'écraser. Lancez
  `python3 scripts/generer-env.py --verifier`, puis `--completer` s'il manque des variables : seules les manquantes
  sont ajoutées, les autres valeurs ne changent pas.
- Gardez une copie de `.env` dans un gestionnaire de mots de passe si les données doivent durer : sans les clés
  `*_ENCRYPTION_KEY`, les données chiffrées ne se relisent plus.
- Facultatif : un certificat stable pour signer les récépissés (`scripts/generer-certificat-recepisse.sh`, sinon un
  certificat éphémère est créé à chaque démarrage) ; l'envoi réel des courriels vers un serveur SMTP de test
  (`SMTP_ACTIF=true` et `SMTP_HOST`, voir les commentaires de `.env`).

Sans Python, `.env.example` explique chaque variable et la commande `openssl` qui génère sa valeur :
`cp .env.example .env`, puis remplacez **toutes** les valeurs de DEV.

## 3. Construire et démarrer

```bash
docker compose up -d --build --wait --wait-timeout 900
docker compose ps -a
```

Résultat attendu : la première commande rend la main quand tous les conteneurs sont sains (10 à 20 minutes la
première fois, environ 3 minutes ensuite). `docker compose ps -a` montre 17 conteneurs `dop-…` en `Up … (healthy)`
et `dop-tls-init` en `Exited (0)` : cette tâche crée les certificats au premier démarrage, puis s'arrête.

L'ordre de démarrage est géré par les healthchecks : configuration et annuaire, puis PostgreSQL, RabbitMQ et Redis,
puis les services, la gateway et l'interface. Seuls les ports 3000 et 8443 sont publiés ; le reste est sur un réseau
interne sans accès à Internet.

Si la commande échoue ou qu'un conteneur reste `unhealthy` : section [Dépannage](#9-dépannage).

## 4. Faire confiance à l'autorité de test

Les certificats HTTPS sont signés par une autorité de test créée au premier démarrage, propre à votre installation
(jamais versionnée). Copiez-la, puis importez-la dans votre navigateur :

```bash
scripts/tls-ca.sh
curl --cacert infra/tls/ca.crt https://localhost:8443/actuator/health
```

Résultat attendu : « Autorite de test copiee dans …/infra/tls/ca.crt » avec son empreinte SHA-256, puis une réponse
qui contient `"status":"UP"`. Sous PowerShell : `docker cp dop-gateway:/tls/ca.crt infra/tls/ca.crt`.

Importer `infra/tls/ca.crt` dans le navigateur ou le système (Windows, macOS, Linux, Firefox) : voir
[tls.md](tls.md). Ensuite, https://localhost:3000 s'ouvre sans avertissement de sécurité.

## 5. Vérifier la plateforme

Le test de fumée parcourt la plateforme comme un utilisateur, par la gateway : routage, jetons, double
authentification, pièce chiffrée, dépôt et récépissé signé, dossier de suivi, rapprochement, score de risque,
journal d'audit, ports fermés, rate limiting.

```bash
DOP_ADMIN_EMAIL="$(grep '^DOP_ADMIN_EMAIL=' .env | cut -d= -f2-)" \
DOP_ADMIN_PASSWORD="$(grep '^DOP_ADMIN_PASSWORD=' .env | cut -d= -f2-)" \
scripts/smoke-test.sh
```

Résultat attendu : une cinquantaine de lignes `OK   - …`, aucune ligne `FAIL`, code de sortie 0 (`echo $?`).

- Le test crée des comptes et une déclaration de test (adresses `@example.com`) et laisse un dossier clôturé : sans
  gêne pour la démonstration.
- Il active la double authentification de l'administrateur et garde son secret dans
  `~/.local/state/dop-smoke/admin@dop.local.totp` (droits 600, hors du dépôt) : voir l'étape 6.

## 6. Première connexion de l'administrateur

L'administrateur doit activer la double authentification (TOTP) à sa première connexion. Deux cas :

| Situation | À faire |
|---|---|
| Vous avez lancé l'étape 5 ou l'étape 7 avant | La double authentification est déjà active. Dans votre application d'authentification, ajoutez un compte avec « saisir une clé », en recopiant le contenu de `~/.local/state/dop-smoke/admin@dop.local.totp` (type : basé sur le temps). |
| Première connexion par le navigateur | Sur https://localhost:3000, connectez-vous avec l'adresse et le mot de passe de `.env`, puis scannez le QR code (la clé est aussi affichée en texte). Pour que les scripts puissent ensuite se connecter comme administrateur, donnez-leur cette clé dans la variable d'environnement `DOP_ADMIN_TOTP_SECRET`, jamais dans un fichier versionné. |

Résultat attendu : les menus « Comptes » et « Journal d'audit » de l'administrateur. L'administrateur n'a
accès à aucun contenu métier : déclarations, listes et dossiers lui sont refusés, c'est voulu (S65).

Créer les autres comptes (autorité de tutelle, magistrats avec leur ressort) : menu « Comptes », un mot de passe
provisoire est affiché une seule fois et doit être changé à la première connexion. Pour une démonstration, l'étape 7
les crée pour vous.

## 7. Charger les données de démonstration

```bash
python3 scripts/donnees-synthetiques.py --env-file .env --temoins
```

Résultat attendu (une à trois minutes) : des lignes `OK   - …` (liste validée, comptes, déclarations, dossiers de
suivi, rapprochements et scores des six témoins), puis le chemin du fichier des comptes :
`~/.local/state/dop-demo/comptes.md` (droits 600, hors du dépôt). Il donne les adresses, mots de passe et secrets TOTP
des comptes de démonstration ; le terminal n'affiche jamais de mot de passe.

Le script lit seulement `DOP_ADMIN_EMAIL` et `DOP_ADMIN_PASSWORD` dans `.env`. Relancé, il ne crée rien en double.
Personnes, options et parcours de démonstration : [donnees-synthetiques.md](donnees-synthetiques.md).

## 8. Exploiter : arrêter, mettre à jour, réinitialiser

| Besoin | Commande | Effet |
|---|---|---|
| Voir l'état | `docker compose ps -a` | sain : `healthy` |
| Lire les journaux d'un service | `docker compose logs -f --tail 100 workflow-service` | nom du service dans `docker-compose.yml` |
| Arrêter, garder les données | `docker compose stop` puis `docker compose start` | même installation au redémarrage |
| Arrêter et retirer les conteneurs | `docker compose down` | volumes (données, certificats) gardés |
| Mettre à jour | `git pull`, `python3 scripts/generer-env.py --verifier` (`--completer` s'il manque une variable), puis `docker compose up -d --build --wait --wait-timeout 900` | migrations Flyway appliquées au démarrage de chaque service |
| Repartir de zéro | `docker compose down -v` puis l'étape 3 | **efface toutes les données**, les certificats et l'autorité de test : refaire les étapes 4 à 7 |
| Changer un secret | modifier `.env`, puis `docker compose up -d` | voir les précautions ci-dessous |

Précautions sur les secrets :

- **Clés `*_ENCRYPTION_KEY`** : une clé changée rend illisibles les données chiffrées avec l'ancienne. Ne la changez
  qu'avec `docker compose down -v` (données effacées).
- **Mots de passe PostgreSQL** (`POSTGRES_PASSWORD`, `*_DB_PASSWORD`) : lus seulement à la création du volume. Les
  changer ensuite demande `docker compose down -v`, ou un `ALTER ROLE` dans PostgreSQL.
- **`JWT_SECRET`** : le changer déconnecte tout le monde (jetons de 15 minutes au plus), sans perte de données.
- Après `docker compose down -v`, supprimez l'entrée de l'administrateur dans votre application d'authentification et
  le fichier `~/.local/state/dop-smoke/admin@dop.local.totp` : il réactivera la double authentification.

**Revenir à la version précédente.** `git switch` vers la version voulue, puis `docker compose up -d --build --wait`.
Les migrations Flyway ne s'annulent pas : si la version plus récente en a appliqué, repartez de zéro
(`docker compose down -v`) ou restaurez les volumes sauvegardés.

## 9. Dépannage

| Symptôme | Cause probable | Solution |
|---|---|---|
| `required variable X is missing a value` ou `X manquant, voir .env.example` | `.env` absent ou d'une version plus ancienne | `python3 scripts/generer-env.py --completer`, puis `--verifier` |
| `generer-env : .env existe déjà` | un `.env` est déjà là | `--verifier` ; pour repartir de zéro, supprimer `.env` **et** `docker compose down -v` |
| `Bind for 0.0.0.0:3000 failed: port is already allocated` (ou 8443) | port pris par un autre programme | arrêter ce programme, puis relancer l'étape 3 |
| `429 Too Many Requests` pendant la construction | Maven Central limite les téléchargements | patienter quelques minutes, relancer la même commande (les dépendances déjà téléchargées restent en cache) |
| `unknown flag: --wait-timeout` | Docker Compose ancien | mettre Docker à jour, ou lancer sans `--wait --wait-timeout 900` puis surveiller `docker compose ps` |
| conteneur `unhealthy`, ou `--wait` qui échoue | démarrage trop lent (mémoire), ou erreur de configuration | `docker compose logs <service>` ; vérifier la mémoire allouée à Docker (8 Go) ; relancer `docker compose up -d --wait` |
| `password authentication failed for user …` dans les journaux | volume PostgreSQL créé avec d'autres mots de passe | remettre les anciens mots de passe dans `.env`, ou `docker compose down -v` (données effacées) |
| avertissement de certificat dans le navigateur | autorité de test non importée, ou recréée par `down -v` | étape 4, puis importer le nouveau `ca.crt` ([tls.md](tls.md)) |
| `tls-ca : autorite introuvable ; la plateforme est-elle demarree` | la plateforme n'est pas démarrée | étape 3 |
| connexion de l'administrateur refusée après le code TOTP | application d'authentification sur l'ancien secret (base recréée) | supprimer l'entrée, se reconnecter : la double authentification est proposée de nouveau |
| le script de données échoue sur la double authentification de l'administrateur | administrateur enrôlé sur un téléphone | donner la clé dans `DOP_ADMIN_TOTP_SECRET` (étape 6) |
| HTTP 503 sur une partie de l'API | un service redémarre ou est arrêté | `docker compose ps -a`, puis `docker compose logs <service>` ; les autres services restent utilisables ([resilience.md](resilience.md)) |
| Windows (Git Bash) : `curl: (60) schannel: the revocation status is unknown` ou `SEC_E_UNTRUSTED_ROOT`, `FAIL ... (000)` au smoke test | le curl de Windows (Schannel) ignore notre autorité de test et vérifie la révocation | `printf 'ssl-no-revoke\ncacert = "%s/infra/tls/ca.crt"\n' "$(pwd -W)" > ~/.curlrc` après l'étape 4 |
| le frontend n'est pas sur le port 3000 | `FRONTEND_PORT` est défini dans `.env` | `export FRONTEND_URL=https://localhost:<port>` avant le smoke test |
| `document-service` redémarre en boucle (`PKCS12KeyStore.engineLoad`) | keystore des récépissés illisible ou mot de passe incohérent | vider `RECEPISSE_KEYSTORE_BASE64` et `RECEPISSE_KEYSTORE_PASSWORD` (certificat éphémère), puis `docker compose up -d document-service` |
| gateway `unhealthy`, `Failed to resolve 'redis'` | conteneur Redis resté d'une ancienne installation, hors du réseau | `docker compose up -d --force-recreate redis`, puis `docker compose restart api-gateway` |
| la page se vide après un rechargement | le jeton est gardé en mémoire, pas dans le navigateur | se reconnecter ; c'est voulu |

Pour signaler un problème : la sortie de `docker compose ps -a` et les dernières lignes de
`docker compose logs <service>`. Les journaux ne contiennent ni mot de passe ni secret ; ne joignez jamais `.env`.

## 10. Validation du guide

Le critère d'acceptation de S76 demande qu'un membre de l'équipe **qui n'a pas écrit ce guide** le suive en entier sur
son poste. Il remplit ce tableau dans une pull request (ou dans le ticket Jira DODP-90) et signale chaque écart au
guide : la PR qui corrige le guide fait partie de la validation.

| | |
|---|---|
| Relecteur (n'a pas écrit le guide) | |
| Date | |
| Système, version de Docker, mémoire allouée | |
| Version suivie (branche et commit, `git log -1 --oneline`) | |

| Étape | Résultat attendu | OK / KO | Remarque |
|---|---|---|---|
| 0. Prérequis | toutes les vérifications passent | | |
| 1. Récupérer le code | dossier `DOP-platforme` | | |
| 2. `.env` | `OK : .env complet …` | | |
| 3. Démarrer | 17 conteneurs `healthy`, `dop-tls-init` en `Exited (0)` | | |
| 4. Autorité de test | `"status":"UP"`, interface sans avertissement | | |
| 5. Test de fumée | aucune ligne `FAIL` | | |
| 6. Administrateur | connecté avec la double authentification | | |
| 7. Données de démonstration | fichier des comptes écrit, témoins vérifiés | | |
| 8. Arrêt et redémarrage | `docker compose stop`, `start` : données conservées | | |
| Durée totale | | | |
