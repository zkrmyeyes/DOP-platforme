# Scénario de démonstration de la soutenance (S78, livrable 6)

Une démonstration de 12 minutes, rejouable à l'identique : mêmes données synthétiques (graine 2026 et six témoins du
rapprochement), mêmes comptes, mêmes résultats attendus à chaque scène. Aucune donnée réelle n'est montrée.

Les libellés entre « » sont ceux de l'interface. Un test (`scripts/tests/test_scenario_demo.py`) vérifie à chaque pull
request qu'ils existent dans l'application, que les comptes et les témoins cités sont ceux que crée le script de
données, et que le déroulé tient en 12 minutes.

| Partie | Contenu |
|---|---|
| [1. Préparer la machine](#1-préparer-la-machine-la-veille) | plateforme, données, comptes, navigateur |
| [2. Déroulé](#2-déroulé-12-minutes) | six scènes minutées et ce que le jury doit voir |
| [3. Plan B](#3-plan-b) | que faire si une scène échoue |
| [4. Répétition générale](#4-répétition-générale) | grille à remplir, au moins une répétition complète |
| [5. Rejouer à l'identique](#5-rejouer-à-lidentique) | remise à zéro après une répétition |

## 1. Préparer la machine (la veille)

Compter 30 à 45 minutes la première fois (construction des images), une dizaine ensuite.

| # | Action | Résultat attendu |
|---|---|---|
| 1 | Suivre le [guide de déploiement](guide-deploiement.md), étapes 0 à 4 | 17 conteneurs `healthy`, `dop-tls-init` en `Exited (0)`, interface sur https://localhost:3000 sans avertissement de certificat |
| 2 | Lancer le test de fumée ([étape 5 du guide](guide-deploiement.md#5-vérifier-la-plateforme)) | une cinquantaine de lignes `OK`, aucune ligne `FAIL` |
| 3 | Charger les données et les témoins (commande ci-dessous) | lignes `OK`, dont les rapprochements et les scores des six témoins, puis le fichier des comptes |
| 4 | Dans une application d'authentification (téléphone), ajouter l'administrateur ([étape 6 du guide](guide-deploiement.md#6-première-connexion-de-ladministrateur)) et le magistrat `magistrat.crc_rabat@dop-demo.test` (secret TOTP dans le fichier des comptes) | deux comptes qui affichent un code à 6 chiffres |
| 5 | Ouvrir les onglets : interface (https://localhost:3000), onglet *Actions* du dépôt sur GitHub, une pull request récente et ses vérifications, un terminal dans le dossier du dépôt | aucune adresse à taper pendant la soutenance |
| 6 | Ouvrir le fichier des comptes sur un écran que le jury ne voit pas | aucun mot de passe sur l'écran projeté |

```bash
python3 scripts/donnees-synthetiques.py --env-file .env --temoins
```

Le fichier des comptes est `~/.local/state/dop-demo/comptes.md` (droits 600, hors du dépôt) : adresses, mots de passe,
secrets TOTP, mot de passe commun des déclarants et liste des témoins. Détails :
[donnees-synthetiques.md](donnees-synthetiques.md).

## 2. Déroulé (12 minutes)

| Scène | Durée | Présente | Message clé |
|---|---|---|---|
| 0. Contexte et architecture | 2 min | à compléter | une plateforme de microservices, deux ports publiés, chaque service vérifie le jeton |
| 1. Le déclarant | 2 min | à compléter | la déclaration déposée donne un récépissé PDF signé |
| 2. Le magistrat | 4 min | à compléter | les dossiers arrivent triés par risque, chaque écart est expliqué puis qualifié |
| 3. L'administrateur | 1 min | à compléter | chaque accès est tracé dans un journal dont on vérifie l'intégrité |
| 4. La sécurité en direct | 1,5 min | à compléter | TLS 1.3 seulement, chemins internes fermés, rate limiting, ports fermés |
| 5. La chaîne DevSecOps | 1,5 min | à compléter | aucune fusion sans les 13 contrôles au vert |

### Scène 0. Contexte et architecture (2 min)

Diapositives : le problème (déclarations du patrimoine et leur contrôle), les quatre acteurs, le schéma d'architecture
([architecture.md](architecture.md)). Annoncer que tout ce qui suit tourne sur cette machine, sur des données
synthétiques.

### Scène 1. Le déclarant (2 min)

Compte : `nadia.alaoui.temoin@dop-demo.test`, mot de passe commun des déclarants (fichier des comptes).

1. Sur https://localhost:3000, « Se connecter ».
2. « Mes déclarations » : la déclaration initiale est déposée. « Consulter ».
3. Étape « Vérification et soumission » : numéro de dépôt, déclaration verrouillée.
4. « Télécharger le récépissé (PDF signé) », ouvrir le PDF et montrer la signature.
5. « Se déconnecter ».

À voir : le bandeau qui rappelle le démonstrateur académique, la déclaration en lecture seule après le dépôt, le
récépissé signé.

### Scène 2. Le magistrat (4 min)

Compte : `magistrat.crc_rabat@dop-demo.test` (mot de passe du fichier des comptes, puis le « Code à 6 chiffres » de
l'application d'authentification).

1. « Dossiers à examiner » : colonnes « Risque » et « Écarts à examiner ».
2. « Trier par » : « Score de risque, le plus élevé d'abord ». Les témoins arrivent dans cet ordre : Hicham Lahlou
   (trois écarts, niveau « Élevé »), Imane Tazi, Omar Berrada et Karim Chraibi (un écart chacun), Soufiane Errami
   (un écart rattaché par le nom) et Nadia Alaoui (aucun écart).
3. « Ouvrir » son dossier, puis « Ouvrir l'examen ».
4. Section « Rapprochement avec les administrations » : trois écarts (villa de Témara à l'ANCFCC, Mercedes-Benz
   Classe G à la NARSA, revenus à la DGI). Carte « Score de risque » : lire les « Facteurs principaux ».
5. Sur l'écart de la villa : « Qualifier l'écart », « Décision » : « Confirmé », « Motif de la décision » : un motif
   court, puis « Enregistrer la décision ». La décision apparaît dans l'« Historique ».
6. Revenir à la liste, ouvrir le dossier de Soufiane Errami, puis « Ouvrir l'examen » : l'écart est rattaché
   « Par le nom seul (homonymie possible) ». Le qualifier en « Faux positif » avec son motif.
7. « Se déconnecter ».

À voir : le tri par risque, l'explication de chaque score, la décision qui reste au magistrat. Les scores attendus de
chaque témoin sont dans [score-risque.md](score-risque.md#démonstration), leurs écarts dans
[rapprochement.md](rapprochement.md#données-de-démonstration).

### Scène 3. L'administrateur (1 min)

Compte : l'administrateur de `.env` (adresse `DOP_ADMIN_EMAIL`), avec son code à 6 chiffres.

1. « Journal d'audit » : « Auteur (adresse e-mail) » : `magistrat.crc_rabat@dop-demo.test`, puis « Filtrer » : les
   lectures de déclarations de la scène 2 apparaissent, avec leur date et leur origine.
2. « Vérifier l'intégrité » : « Journal intègre ».
3. « Se déconnecter ».

À voir : l'administrateur voit qui a consulté quoi, mais n'a accès à aucune déclaration (S65).

### Scène 4. La sécurité en direct (1,5 min)

Dans le terminal, à la racine du dépôt :

```bash
docker compose ps --format 'table {{.Service}}\t{{.Status}}\t{{.Ports}}'
echo | openssl s_client -connect localhost:8443 -tls1_2 2>&1 | grep -i -m1 alert
DOP_ADMIN_EMAIL="$(grep '^DOP_ADMIN_EMAIL=' .env | cut -d= -f2-)" \
DOP_ADMIN_PASSWORD="$(grep '^DOP_ADMIN_PASSWORD=' .env | cut -d= -f2-)" \
scripts/smoke-test.sh
```

À voir : seuls l'interface (3000) et la gateway (8443) publient un port ; une connexion en TLS 1.2 est refusée ; le
test de fumée affiche une cinquantaine de lignes `OK` en une quinzaine de secondes, dont les chemins internes fermés
(404), le rate limiting (429) et les ports des services fermés.

### Scène 5. La chaîne DevSecOps (1,5 min)

Sur GitHub :

1. Une pull request récente, onglet des vérifications : les jobs au vert, le commentaire SonarCloud (quality gate).
2. L'onglet *Actions*, dernière exécution du workflow `dast.yml` : le résumé du scan OWASP ZAP (aucune règle en échec).
3. Si le temps le permet : un échec réel et sa correction, par exemple le test de résilience de la pull request 66.

À voir : chaque outil bloque la fusion au-delà d'un seuil écrit ([ci-cd.md](ci-cd.md)).

## 3. Plan B

| Incident | Réaction |
|---|---|
| Un conteneur n'est pas `healthy` | `docker compose ps -a`, puis `docker compose restart <service>` ; les autres scènes restent possibles, un service arrêté ne bloque que ses routes |
| Code à 6 chiffres refusé | vérifier l'heure du téléphone ; attendre le code suivant (30 secondes) |
| Réseau absent le jour J | scènes 0 à 4 en local, sans Internet ; scène 5 sur les captures des diapositives |
| Plateforme inutilisable | passer l'enregistrement vidéo de la répétition générale, puis répondre aux questions sur le schéma d'architecture |

## 4. Répétition générale

Au moins une répétition complète, chronométrée, sur la machine de la soutenance, puis une remise à zéro (partie 5).

| | |
|---|---|
| Date | |
| Machine et version suivie (`git log -1 --oneline`) | |
| Durée totale mesurée | |
| Enregistrement vidéo (plan B) | |

| Scène | Durée mesurée | OK / KO | Remarque |
|---|---|---|---|
| Scène 0 | | | |
| Scène 1 | | | |
| Scène 2 | | | |
| Scène 3 | | | |
| Scène 4 | | | |
| Scène 5 | | | |

## 5. Rejouer à l'identique

La scène 2 laisse des examens ouverts et des écarts qualifiés : pour retrouver l'état de départ, effacer les données
de la plateforme (volumes Docker, y compris les certificats), puis recharger. Le `.env` ne change pas.

```bash
docker compose down -v
docker compose up -d --wait --wait-timeout 900
scripts/tls-ca.sh
```

Puis importer la nouvelle autorité de test dans le navigateur ([étape 4 du guide](guide-deploiement.md#4-faire-confiance-à-lautorité-de-test)),
reprendre les actions 2 à 4 de la partie 1, et remplacer dans l'application d'authentification les comptes de
l'administrateur et du magistrat : leurs secrets TOTP ont changé.
