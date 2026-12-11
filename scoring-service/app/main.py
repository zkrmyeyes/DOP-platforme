import os
import secrets
from contextlib import asynccontextmanager
from typing import Annotated

from fastapi import Depends, FastAPI, HTTPException, status
from fastapi.security import HTTPBasic, HTTPBasicCredentials
from pydantic import BaseModel, ConfigDict, Field

from app.annuaire import annuaire_depuis_environnement
from app.modele import FACTEURS_MAX, INDICATEURS, SEUIL_ELEVE, SEUIL_MOYEN, VERSION, ModeleRisque

# S31/S34 : compte de service de reconciliation-service, seul appelant des points d'entrée /interne/** (HTTP Basic,
# comme les services Java). Mot de passe : RECONCILIATION_SERVICE_PASSWORD (.env, jamais versionné). La gateway ne
# route jamais un chemin « interne » (404), et scoring-service n'est joignable que sur le réseau isolé dop-net.
COMPTE_SERVICE = "reconciliation-service"
MOT_DE_PASSE_MIN = 16


class Indicateurs(BaseModel):
    """S34 - Indicateurs d'une déclaration, calculés par reconciliation-service : des nombres, aucune donnée nominative."""

    model_config = ConfigDict(extra="forbid")

    ecartsImmobiliers: int = Field(ge=0, le=100, description="titres fonciers non déclarés, rattachés par le CIN")
    ecartsVehicules: int = Field(ge=0, le=100, description="véhicules non déclarés, rattachés par le CIN")
    ecartsRevenus: int = Field(ge=0, le=10, description="revenus sous-déclarés au regard de la DGI")
    ecartsParNom: int = Field(ge=0, le=100, description="écarts rattachés par le seul nom (homonymie possible)")
    patrimoineSurRevenus: float = Field(ge=0, le=1_000_000, description="patrimoine déclaré / revenus annuels")
    progressionPatrimoine: float = Field(ge=-1_000_000, le=1_000_000,
                                         description="hausse du patrimoine / revenus depuis la déclaration précédente")
    depotHorsDelai: bool


class FacteurReponse(BaseModel):
    code: str
    valeur: float
    part: int = Field(description="part de la hausse du risque due à ce facteur, en %")


class EvaluationReponse(BaseModel):
    score: int = Field(ge=0, le=100)
    niveau: str
    facteurs: list[FacteurReponse]
    modele: str


def creer_app(mot_de_passe: str | None, modele: ModeleRisque | None = None) -> FastAPI:
    """Application FastAPI ; sans mot de passe de compte de service valide, /interne/** répond 503."""
    risque = modele or ModeleRisque()
    attendu = mot_de_passe.encode() if mot_de_passe and len(mot_de_passe) >= MOT_DE_PASSE_MIN else None
    basic = HTTPBasic(auto_error=False)

    def compte_de_service(identifiants: Annotated[HTTPBasicCredentials | None, Depends(basic)]) -> None:
        if attendu is None:
            raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE,
                                "Compte de service non configuré (RECONCILIATION_SERVICE_PASSWORD)")
        # comparaisons en temps constant, toutes deux évaluées
        compte = identifiants is not None and secrets.compare_digest(identifiants.username.encode(), COMPTE_SERVICE.encode())
        mot = identifiants is not None and secrets.compare_digest(identifiants.password.encode(), attendu)
        if not (compte and mot):
            raise HTTPException(status.HTTP_401_UNAUTHORIZED, "Identifiants du compte de service requis",
                                headers={"WWW-Authenticate": 'Basic realm="interne"'})

    @asynccontextmanager
    async def cycle_de_vie(_app: FastAPI):
        # S61 : inscription dans l'annuaire des services (docker compose : EUREKA_URL), retrait à l'arrêt
        annuaire = annuaire_depuis_environnement()
        if annuaire is not None:
            annuaire.demarrer()
        yield
        if annuaire is not None:
            annuaire.arreter()

    # Sans documentation interactive : la gateway route /scoring/** et seule la santé doit y répondre.
    app = FastAPI(title="scoring-service", description="Démonstrateur académique", lifespan=cycle_de_vie,
                  docs_url=None, redoc_url=None, openapi_url=None)

    @app.get("/health")
    def health():
        return {"status": "UP"}

    @app.post("/interne/score", response_model=EvaluationReponse, dependencies=[Depends(compte_de_service)])
    def score(indicateurs: Indicateurs) -> EvaluationReponse:
        """S34/S36 - Score de 0 à 100, niveau et facteurs principaux (au plus 3) d'une déclaration."""
        e = risque.evaluer(indicateurs.model_dump())
        return EvaluationReponse(score=e.score, niveau=e.niveau, modele=VERSION,
                                 facteurs=[FacteurReponse(code=f.code, valeur=f.valeur, part=f.part) for f in e.facteurs])

    @app.get("/interne/modele", dependencies=[Depends(compte_de_service)])
    def description_du_modele() -> dict:
        """Fiche du modèle : algorithme, données d'entraînement, qualité mesurée, poids des indicateurs, seuils."""
        return {
            "version": VERSION,
            "algorithme": "régression logistique sur indicateurs standardisés (scikit-learn)",
            "donnees": f"{risque.profils} profils synthétiques (graine fixe), aucune donnée réelle",
            "auc": round(risque.auc, 3),
            "tauxDeRisque": round(risque.taux_a_risque, 3),
            "poids": risque.poids(),
            "indicateurs": [i.nom for i in INDICATEURS],
            "seuils": {"MOYEN": SEUIL_MOYEN, "ELEVE": SEUIL_ELEVE},
            "facteursMax": FACTEURS_MAX,
        }

    return app


app = creer_app(os.environ.get("RECONCILIATION_SERVICE_PASSWORD"))
