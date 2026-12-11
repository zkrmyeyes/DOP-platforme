# scoring-service

Score de risque des déclarations (S34 à S36, FR-31 à FR-33) : régression logistique (scikit-learn) entraînée au
démarrage sur des profils synthétiques, exposée par FastAPI (port 8090). Fiche du modèle, indicateurs et facteurs :
`docs/score-risque.md`.

```bash
python -m venv .venv && source .venv/bin/activate
pip install -r requirements-dev.txt      # requirements.txt (service, versions figées) et outils de test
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

## Inscription dans l'annuaire (S61)

Dans docker compose, le service s'inscrit dans l'annuaire des services (`discovery-service`, Eureka) par son API REST
(`app/annuaire.py`, bibliothèque standard seulement) : inscription au démarrage, bail renouvelé toutes les 10 s,
nouvelle inscription si l'annuaire l'a oublié, retrait à l'arrêt. La gateway le trouve ainsi sous `lb://scoring-service`.
Actif seulement si `EUREKA_URL` est défini ; mot de passe du compte `eureka` : `EUREKA_PASSWORD` (`.env`).
Voir `docs/configuration-centralisee.md`.
