# scoring-service

Score de risque par IA (FR-31 à FR-33). Python / scikit-learn exposé via FastAPI (port 8090).

```bash
python -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --port 8090
```

## Inscription dans l'annuaire (S61)

Dans docker compose, le service s'inscrit dans l'annuaire des services (`discovery-service`, Eureka) par son API REST
(`app/annuaire.py`, bibliothèque standard seulement) : inscription au démarrage, bail renouvelé toutes les 10 s,
nouvelle inscription si l'annuaire l'a oublié, retrait à l'arrêt. La gateway le trouve ainsi sous `lb://scoring-service`.
Actif seulement si `EUREKA_URL` est défini ; mot de passe du compte `eureka` : `EUREKA_PASSWORD` (`.env`).
Voir `docs/configuration-centralisee.md`.
