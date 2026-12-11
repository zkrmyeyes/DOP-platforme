from contextlib import asynccontextmanager

from fastapi import FastAPI

from app.annuaire import annuaire_depuis_environnement


@asynccontextmanager
async def cycle_de_vie(_app: FastAPI):
    # S61 : inscription dans l'annuaire des services (docker compose : EUREKA_URL), retrait à l'arrêt
    annuaire = annuaire_depuis_environnement()
    if annuaire is not None:
        annuaire.demarrer()
    yield
    if annuaire is not None:
        annuaire.arreter()


app = FastAPI(title="scoring-service", description="Démonstrateur académique", lifespan=cycle_de_vie)


@app.get("/health")
def health():
    return {"status": "UP"}
