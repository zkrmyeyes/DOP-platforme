# Chiffrement en transit : TLS 1.3 (S57 / DODP-71, NF-01)

Critères d'acceptation : la gateway ne parle qu'en HTTPS TLS 1.3 ; le trafic entre services est chiffré ou passe par
un réseau isolé documenté ; les certificats de test sont générés, jamais versionnés.

## Ce qui est en place

Seuls deux ports sont publiés sur la machine, tous deux en HTTPS, **TLS 1.3 uniquement** :

| Adresse | Service | HTTP en clair | TLS 1.2 ou moins |
|---|---|---|---|
| `https://localhost:3000` | interface web (nginx) | redirigé (301) vers la même adresse en HTTPS | refusé |
| `https://localhost:8443` | API Gateway (Spring Cloud Gateway, profil `tls`) | refusé : aucun port HTTP | refusé |

```
Navigateur ──HTTPS TLS 1.3──> frontend :3000 ──HTTPS TLS 1.3, certificat vérifié──> api-gateway :8443
curl, scripts ───────────────HTTPS TLS 1.3──────────────────────────────────────────> api-gateway :8443
                              (réseau dop-edge : la gateway et le frontend, seuls à publier un port)

api-gateway ──HTTP──> auth, assujettis, declaration, document, workflow, notification, audit... ;
                      PostgreSQL, RabbitMQ, Redis
                              (réseau dop-net : isolé, ni port publié ni accès à Internet)
```

- **Navigateur et clients vers la plateforme** : HTTPS TLS 1.3 sur les deux seuls ports publiés.
- **Frontend vers gateway** : nginx relaie `/api` en HTTPS TLS 1.3 et vérifie le certificat de la gateway (nom
  `api-gateway`, signé par l'autorité de test). Un certificat inconnu ou un autre nom donnent une erreur 502, jamais un
  envoi en clair.
- **Entre les services** : réseau Docker **isolé** `dop-net` (`internal: true`). Le trafic y circule en HTTP sans
  jamais quitter ce réseau : aucun service n'y publie de port, aucun n'a d'accès à Internet, et seule la gateway,
  rattachée aussi à `dop-edge`, y entre depuis l'extérieur. Les bases PostgreSQL, RabbitMQ et Redis n'existent que
  sur ce réseau. Le frontend n'y est pas : il ne voit que la gateway.

### Pourquoi un réseau isolé plutôt que TLS entre tous les services

Le critère accepte l'un ou l'autre ; le choix est expliqué dans `docs/decisions/0006-tls-bordure-reseau-isole.md`.
En bref : chiffrer chaque appel interne demanderait un certificat par service, la confiance dans l'autorité dans dix
services Spring, le service Python, PostgreSQL, RabbitMQ et Redis, et leur renouvellement, pour un trafic qui ne sort
jamais d'un réseau sans accès extérieur. En production, ce rôle reviendrait à un maillage de services (mTLS automatique,
par exemple Istio ou Linkerd) ou aux NetworkPolicies de Kubernetes.

## Certificats de test : générés, jamais versionnés

Le service `tls-init` de `docker-compose.yml` (image `infra/tls`) les crée au premier démarrage dans le volume Docker
`dop-tls`, puis s'arrête. La gateway et le frontend attendent qu'il ait réussi, et montent le volume en lecture seule.
Aucun certificat n'est dans le dépôt (`.gitignore` : `*.crt`, `*.key`, `*.pem`...) ni dans une image.

| Fichier | Contenu | Droits |
|---|---|---|
| `ca.crt` | autorité de test, à donner aux clients | lisible par tous |
| `gateway.crt`, `gateway.key` | certificat de la gateway : `api-gateway`, `localhost`, `127.0.0.1`, `::1` | clé : utilisateur 10001 (la gateway) seul |
| `frontend.crt`, `frontend.key` | certificat du frontend : `frontend`, `localhost`, `127.0.0.1`, `::1` | clé : groupe 10001, donné à nginx par `group_add` |

- Clés EC P-256, signatures SHA-256 ; certificats de serveur valables 397 jours (maximum accepté par les navigateurs),
  autorité 825 jours.
- **La clé de l'autorité est détruite** dès les deux certificats signés : personne ne peut signer d'autre certificat
  avec elle. L'autorité est en plus limitée à ces seuls noms (`nameConstraints`).
- `tls-init` repasse à chaque `docker compose up` : il garde les certificats valables encore plus de 30 jours, sinon il
  régénère le tout (nouvelle autorité). Il faut alors redémarrer la gateway et le frontend
  (`docker compose restart api-gateway frontend`) et redonner la nouvelle autorité aux clients.
- `docker compose down -v` efface aussi le volume `dop-tls` : nouvelle autorité au démarrage suivant.

## Faire confiance à l'autorité de test

1. Copier l'autorité depuis la plateforme démarrée :

   ```bash
   scripts/tls-ca.sh                                 # écrit infra/tls/ca.crt (ignoré par git) et son empreinte
   docker cp dop-gateway:/tls/ca.crt infra/tls/ca.crt   # même chose, depuis PowerShell
   ```

   L'empreinte SHA-256 affichée doit être celle des journaux de `tls-init` (`docker compose logs tls-init`).

2. L'importer comme autorité racine, puis rouvrir le navigateur :

   | Système ou navigateur | Commande ou menu |
   |---|---|
   | Windows (Chrome, Edge) | `certutil -user -addstore Root infra\tls\ca.crt` (magasin de l'utilisateur, confirmer l'avertissement) |
   | macOS (Safari, Chrome) | `security add-trusted-cert -r trustRoot -k ~/Library/Keychains/login.keychain-db infra/tls/ca.crt` |
   | Linux (Chrome, Chromium) | `certutil -d sql:$HOME/.pki/nssdb -A -t "C,," -n "DOP - autorite de test locale" -i infra/tls/ca.crt` (paquet `libnss3-tools`) |
   | Firefox | Paramètres > Vie privée et sécurité > Certificats > Afficher les certificats > Autorités > Importer, puis « Confirmer cette AC pour identifier des sites web » |

   Sans import, le navigateur affiche un avertissement : on peut continuer pour une démonstration, mais la connexion est
   signalée comme non sûre. Après la démonstration, retirer l'autorité (Windows :
   `certutil -user -delstore Root "DOP - autorite de test locale"`).

3. En ligne de commande et dans les scripts :

   ```bash
   curl --cacert infra/tls/ca.crt https://localhost:8443/actuator/health
   ./scripts/smoke-test.sh            # copie l'autorité de la plateforme démarrée, ou prend DOP_CA=chemin/ca.crt
   python3 scripts/donnees-synthetiques.py --env-file .env   # autorité : DOP_CA, sinon infra/tls/ca.crt
   NODE_EXTRA_CA_CERTS=../infra/tls/ca.crt npm run dev    # frontend en développement (proxy Vite vers la gateway)
   ```

## HSTS

L'en-tête `Strict-Transport-Security` n'est pas envoyé : le démonstrateur est servi sur `localhost`, et le navigateur
imposerait alors HTTPS à tous les ports de `localhost` (autres projets compris). En production, derrière un vrai nom
de domaine et des certificats d'une autorité publique, l'ajouter dans `frontend/nginx.conf`
(`add_header Strict-Transport-Security "max-age=31536000" always;`). Le rapport ZAP peut le signaler en avertissement.

## Mettre à jour une installation existante

```bash
git pull
docker compose down          # garde les données (volumes) ; recrée ensuite le réseau dop-net, désormais isolé
docker compose up -d --build
scripts/tls-ca.sh            # puis importer infra/tls/ca.crt (étape 2 ci-dessus)
```

Les adresses deviennent `https://localhost:3000` (interface) et `https://localhost:8443` (API) ; le port 8080 n'est plus
publié. Dans `.env`, `DOP_URL_FRONTEND=https://localhost:3000` (lien de réinitialisation du mot de passe ; une ancienne
valeur en `http://` est redirigée).

**Serveur SMTP de test** : `notification-service` n'a plus d'accès en dehors de `dop-net`. Pour recevoir les courriels
dans Mailpit, le lancer sur ce réseau (interface sur `http://localhost:8025`, pour cette machine seulement) :

```bash
docker run -d --name dop-mailpit --network dop-edge -p 127.0.0.1:8025:8025 axllent/mailpit:v1.34.1
docker network connect dop-net dop-mailpit
# .env : SMTP_ACTIF=true et SMTP_HOST=dop-mailpit, puis : docker compose up -d notification-service
docker rm -f dop-mailpit     # avant un docker compose down, qui ne retire pas un réseau encore utilisé
```

## Vérifications automatiques

| Où | Ce qui est vérifié |
|---|---|
| `api-gateway` : `TlsTests` | réponse en TLS 1.3 avec l'autorité de test ; TLS 1.2 refusé ; HTTP en clair refusé ; client qui ne connaît pas l'autorité refusé |
| `scripts/tests/test_certificats_tls.py` | fichiers et droits (clé de l'autorité absente) ; noms, clé EC P-256, durée ; contraintes de noms de l'autorité ; poignée de main TLS 1.3 vérifiée par Python pour chaque nom ; autre nom ou autre autorité refusés ; certificats gardés au 2e passage, tout régénéré si un fichier manque ou expire dans moins de 30 jours |
| `scripts/tests/test_donnees_synthetiques.py` | chargement des données de démonstration en HTTPS TLS 1.3 ; arrêt immédiat, avec la marche à suivre, si l'autorité n'est pas la bonne |
| Conftest (`infra/policies/compose.rego`) | `dop-net` isolé ; seuls la gateway et le frontend sur un réseau non isolé ; une tâche ponctuelle (`tls-init`) n'est jamais relancée en boucle |
| DAST (`dast.yml`), étape « TLS 1.3 » | `openssl s_client` : TLS 1.3 accepté et certificat vérifié, TLS 1.2 refusé, sur les ports 8443 et 3000 ; HTTP en clair refusé (gateway) ou redirigé (frontend) ; `dop-net` isolé ; aucun accès à Internet depuis un service |
| DAST, test de fumée, test de pannes et ZAP | tout passe en HTTPS, certificat vérifié (`DOP_CA`) |

## Fichiers

- `infra/tls/Dockerfile`, `infra/tls/generer-certificats.sh` : image et script de `tls-init`.
- `api-gateway/src/main/resources/application-tls.yml` : HTTPS seul, TLS 1.3 (bundle SSL PEM de Spring Boot).
- `frontend/nginx.conf` : HTTPS TLS 1.3, redirection du HTTP en clair, relais `/api` vérifié vers la gateway.
- `docker-compose.yml` : service `tls-init`, volume `dop-tls`, réseaux `dop-net` (isolé) et `dop-edge`.
- `scripts/tls-ca.sh` : copie de l'autorité de test pour les clients.
