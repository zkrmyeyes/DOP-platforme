# scoring-service

Score de risque des déclarations (S34 à S36, FR-31 à FR-33) : régression logistique (scikit-learn) entraînée au
démarrage sur des profils synthétiques, exposée par FastAPI (port 8090). Fiche du modèle, indicateurs et facteurs :
`docs/score-risque.md`.

```bash
python -m venv .venv && source .venv/bin/activate
pip install --require-hashes --only-binary=:all: -r requirements-dev.txt   # service et outils de test (verrou)
python -m pytest
RECONCILIATION_SERVICE_PASSWORD=<16 caractères au moins> uvicorn app.main:app --port 8090
```

| Point d'entrée | Accès | Rôle |
|---|---|---|
| `GET /health` | public (routé par la gateway : `/scoring/health`) | santé |
| `POST /interne/score` | compte de service `reconciliation-service` (HTTP Basic) | score de 0 à 100, niveau, facteurs principaux |
| `GET /interne/modele` | idem | fiche du modèle : données, AUC, poids, seuils |

Sans `RECONCILIATION_SERVICE_PASSWORD` (16 caractères au moins), `/interne/**` répond 503. La gateway ne route
jamais un chemin `interne` (404).

## Dépendances

| Fichier | Contenu |
|---|---|
| `requirements.in` | dépendances directes du service, versions figées |
| `requirements.txt` | verrou de l'image Docker : toutes les dépendances, transitives comprises, avec leurs empreintes SHA-256 |
| `requirements-dev.in`, `requirements-dev.txt` | idem, avec les outils de test (CI), jamais dans l'image |

L'image et la CI installent le verrou avec `pip install --require-hashes --only-binary=:all:` : un paquet modifié
sur l'index (empreinte différente) ou une version non listée fait échouer l'installation, et seules des roues
binaires sont acceptées, sans script d'installation (`setup.py`) exécuté. Le verrou est résolu pour Linux et
Python 3.12 (CI et image) ; sous Windows ou macOS, lancer les tests dans un conteneur ou WSL, ou installer
`requirements-dev.in` sans verrou.

Pour changer une version : modifier le fichier `.in`, puis régénérer les deux verrous avec pip-tools (Python 3.12) :

```bash
pip install pip-tools
pip-compile --generate-hashes --allow-unsafe --strip-extras --output-file=requirements.txt requirements.in
pip-compile --generate-hashes --allow-unsafe --strip-extras --output-file=requirements-dev.txt requirements-dev.in
```

Dependabot (`.github/dependabot.yml`, écosystème pip) fait de même dans ses pull requests.

## Inscription dans l'annuaire (S61)

Dans docker compose, le service s'inscrit dans l'annuaire des services (`discovery-service`, Eureka) par son API REST
(`app/annuaire.py`, bibliothèque standard seulement) : inscription au démarrage, bail renouvelé toutes les 10 s,
nouvelle inscription si l'annuaire l'a oublié, retrait à l'arrêt. La gateway le trouve ainsi sous `lb://scoring-service`.
Actif seulement si `EUREKA_URL` est défini ; mot de passe du compte `eureka` : `EUREKA_PASSWORD` (`.env`).
Voir `docs/configuration-centralisee.md`.
