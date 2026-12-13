# Gestion des secrets (S52 / NF-04)

**Règle d'or : aucun secret (mot de passe, clé, token, certificat) n'est versionné.**
Les secrets vivent hors du dépôt et sont injectés à l'exécution.

## 1. Où vivent les secrets

| Contexte | Stockage | Injection |
|---|---|---|
| CI (GitHub Actions) | *Settings → Secrets and variables → Actions* | `${{ secrets.NOM }}` dans `env:` d'un step |
| Développement local, démonstration | Fichier `.env` (ignoré par git, droits 600), créé par `python3 scripts/generer-env.py` avec des valeurs aléatoires propres à l'installation | `docker compose` (variables lues dans `.env`) ou variables d'environnement du shell/IDE |
| Production / staging | Variables d'environnement de la plateforme, ou Vault (voir §6) | Variables d'environnement lues par l'application |

Le dépôt ne contient que des **noms** de variables (`.env.example`, `application.yml`), jamais leurs **valeurs**.
C'est aussi le cas de la configuration centralisée (`config-repo/`, S61) : un secret n'y figure que sous la forme
`${VARIABLE}`, résolue par chaque service dans son propre environnement ; un test le vérifie (voir
[configuration-centralisee.md](configuration-centralisee.md)).

## 2. Inventaire des secrets

> À compléter par l'équipe : une ligne par secret.

| Variable | Usage | Où est-elle définie | Propriétaire |
|---|---|---|---|
| `SONAR_TOKEN` | Analyse SonarCloud | Secret GitHub Actions | |
| `NVD_API_KEY` | OWASP Dependency-Check | Secret GitHub Actions | |
| `POSTGRES_PASSWORD` | Compte d'administration du serveur PostgreSQL (`dop_admin`), utilisé seulement pour créer les bases au premier démarrage (S59) | `.env` local / env prod ; aléatoire en CI | |
| `AUTH_DB_PASSWORD`, `ASSUJETTIS_DB_PASSWORD`, `DECLARATION_DB_PASSWORD`, `DOCUMENT_DB_PASSWORD`, `WORKFLOW_DB_PASSWORD`, `NOTIFICATION_DB_PASSWORD`, `AUDIT_DB_PASSWORD` | Compte PostgreSQL de chaque service, propriétaire de sa seule base (S59). Passé au service sous le nom `DB_PASSWORD` | `.env` local / env prod ; aléatoire en CI | |
| `JWT_SECRET` | Signature des JWT | `.env` local / env prod | |
| `MFA_ENCRYPTION_KEY` | Chiffrement AES-256-GCM des secrets TOTP (auth-service) | `.env` local / env prod | |
| `DECLARATION_ENCRYPTION_KEY` | Chiffrement AES-256-GCM des données sensibles des déclarations (S53) | `.env` local / env prod | Zakaria |
| `DOCUMENT_ENCRYPTION_KEY` | Chiffrement AES-256-GCM des pièces justificatives et des récépissés (S23), clé propre à document-service | `.env` local / env prod ; aléatoire en CI | |
| `WORKFLOW_ENCRYPTION_KEY` | Chiffrement AES-256-GCM des motifs, observations et réponses des dossiers de suivi (S27, S28, S30), clé propre à workflow-service | `.env` local / env prod ; aléatoire en CI | |
| `EUREKA_PASSWORD` | Compte `eureka` de l'annuaire des services (S61) : inscription des services et lecture par la gateway. Hexadécimal (placé dans l'adresse de l'annuaire) | `.env` local / env prod ; aléatoire en CI | |
| `CONFIG_SERVER_PASSWORD` | Compte `config` du serveur de configuration centralisée (S61), lu par chaque service Java au démarrage | `.env` local / env prod ; aléatoire en CI | |
| `RABBITMQ_USER` / `RABBITMQ_PASSWORD` | Compte du broker RabbitMQ, utilisé par les services pour le journal d'audit et les événements (S62) | `.env` local / env prod ; aléatoire en CI | |
| `DOP_ADMIN_EMAIL` / `DOP_ADMIN_PASSWORD` | Compte administrateur créé au premier démarrage d'auth-service ; double authentification à activer à la première connexion (S64) | `.env` local / env prod ; aléatoire en CI | |
| `RECONCILIATION_SERVICE_PASSWORD` | Compte de service de reconciliation-service : appels internes `/interne/**` vers assujettis-, declaration-, workflow- et scoring-service (S31, S34), 16 à 72 caractères | `.env` local / env prod ; aléatoire en CI | |
| `RECEPISSE_KEYSTORE_BASE64` / `RECEPISSE_KEYSTORE_PASSWORD` | Optionnel : certificat et clé privée qui signent les récépissés PDF (S24), keystore PKCS#12 en Base64. Vides : certificat éphémère | `.env` local (`scripts/generer-certificat-recepisse.sh`) / env prod | |

## 3. Comment les utiliser dans le code

**Spring Boot (`application.yml`)** : référencer une variable, sans valeur par défaut pour les secrets, afin que l'application refuse de démarrer si elle manque.
```yaml
spring:
  datasource:
    password: ${DB_PASSWORD}
app:
  jwt:
    secret: ${JWT_SECRET}
```

**Docker Compose** : `:?` fait échouer le démarrage si la variable est absente.
```yaml
services:
  db:
    environment:
      POSTGRES_PASSWORD: ${DB_PASSWORD:?DB_PASSWORD manquant}
  backend:
    env_file: .env
```

**Python (scoring-service)**
```python
import os
DB_PASSWORD = os.environ["DB_PASSWORD"]   # KeyError si absent : voulu
```

**GitHub Actions**
```yaml
- name: Étape qui a besoin d'un secret
  env:
    SONAR_TOKEN: ${{ secrets.SONAR_TOKEN }}
  run: ./commande
```
Ne jamais faire `echo "$SECRET"`. GitHub masque les secrets enregistrés dans les logs, mais pas leurs dérivés (base64, extraits).

**Frontend** : tout ce qui est embarqué dans le build (`VITE_*`, `REACT_APP_*`, `NEXT_PUBLIC_*`, etc.) est **public**. Aucun secret côté frontend : il passe par le backend.

## 4. Procédures

### Ajouter un nouveau secret
1. Ajouter la variable (nom uniquement, valeur factice) dans `.env.example`.
2. La déclarer dans `scripts/generer-env.py` : un nom en `*_PASSWORD` ou `*_ENCRYPTION_KEY` est généré tout seul ;
   sinon, l'ajouter à la génération ou aux valeurs reprises. Une variable inconnue arrête le script, ses tests et la
   DAST : un secret ne peut pas partir avec sa valeur de DEV.
3. La lire via variable d'environnement dans le code ou la config (§3).
4. Créer la valeur réelle : secret GitHub (CI) et/ou configuration de l'environnement cible.
5. Ajouter la ligne à l'inventaire (§2).
6. Ouvrir la PR : le scan gitleaks doit passer.

### Démarrer en local
```bash
python3 scripts/generer-env.py              # .env avec des secrets aléatoires, aucune valeur affichée
python3 scripts/generer-env.py --verifier   # contrôle : variables manquantes ou vides, valeurs de DEV, formats
docker compose up -d --build --wait
```
Un `.env` existant n'est jamais écrasé ; `--completer` lui ajoute les variables apparues depuis. Le fichier `.env` est
dans `.gitignore` et ne doit jamais être commité ni partagé par mail/chat. Pour garder les données d'une installation,
conserver une copie de `.env` dans le gestionnaire de mots de passe de l'équipe (les clés `*_ENCRYPTION_KEY` perdues
rendent les données chiffrées illisibles). Étapes complètes : `docs/guide-deploiement.md`.

### Rotation
- Rotation tous les **90 jours** pour les tokens et clés, et **immédiatement** en cas de départ d'un membre ayant eu accès.
- Procédure : générer la nouvelle valeur chez le fournisseur → mettre à jour le secret (GitHub / env / Vault) → redéployer → révoquer l'ancienne valeur.

### Fuite d'un secret (incident)
1. **Révoquer et régénérer immédiatement** le secret chez le fournisseur. Supprimer le fichier ou le commit ne suffit pas : l'historique git et les forks conservent la valeur.
2. Mettre à jour le secret partout où il est utilisé.
3. Vérifier les logs d'accès du service concerné sur la période d'exposition.
4. Si la valeur est dans l'historique, la purger (`git filter-repo`) après la révocation, et prévenir l'équipe de re-cloner.
5. Noter l'incident (date, cause, correctif).

## 5. Contrôles automatiques

- **CI** : `.github/workflows/secrets-scan.yml` lance gitleaks sur tout l'historique à chaque push/PR et fait échouer le build en cas de détection. Il bloque aussi les fichiers sensibles versionnés (`.env`, `*.pem`, `*.jks`…).
- **Local (recommandé)** : hook pre-commit qui bloque avant même le commit.
  ```bash
  pip install pre-commit
  pre-commit install
  ```
- **Faux positifs** : les ajouter dans `.gitleaks.toml` (`[allowlist]`) avec une justification en commentaire dans la PR. Ne jamais allowlister un vrai secret : le révoquer.
- **Branch protection** : le job `Gitleaks` doit être un status check obligatoire sur `main`.

## 6. Évolution vers Vault (optionnel)

Aujourd'hui : variables d'environnement. Si l'équipe adopte HashiCorp Vault (ou le gestionnaire de secrets du cloud), seule la source change : l'application continue de lire des variables d'environnement, alimentées par Vault Agent, `spring-cloud-vault` ou l'orchestrateur. Le code et la CI ne changent pas.

