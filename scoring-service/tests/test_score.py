"""S34 à S36 - Modèle de score de risque et point d'entrée interne de scoring-service."""

import base64

import pytest
from fastapi.testclient import TestClient

from app.main import COMPTE_SERVICE, creer_app
from app.modele import FACTEURS_MAX, ModeleRisque, niveau, profils_synthetiques

MOT_DE_PASSE = "mot-de-passe-de-test-scoring"
SAIN = {"ecartsImmobiliers": 0, "ecartsVehicules": 0, "ecartsRevenus": 0, "ecartsParNom": 0,
        "patrimoineSurRevenus": 4.0, "progressionPatrimoine": 0.0, "depotHorsDelai": False}


@pytest.fixture(scope="module")
def modele():
    return ModeleRisque()


@pytest.fixture(scope="module")
def client(modele):
    return TestClient(creer_app(MOT_DE_PASSE, modele))


def basic(compte=COMPTE_SERVICE, mot_de_passe=MOT_DE_PASSE):
    return {"Authorization": "Basic " + base64.b64encode(f"{compte}:{mot_de_passe}".encode()).decode()}


# ---------------------------------------------------------------- modèle

def test_entraine_sur_des_profils_synthetiques_toujours_identiques(modele):
    x1, y1 = profils_synthetiques()
    x2, y2 = profils_synthetiques()
    assert (x1 == x2).all() and (y1 == y2).all()
    assert x1.shape == (6000, 7)
    assert 0.1 < y1.mean() < 0.4
    assert ModeleRisque().poids() == modele.poids()
    assert modele.auc >= 0.8                                  # mesurée sur 25 % des profils, mis de côté


def test_chaque_indicateur_augmente_le_risque(modele):
    assert all(p > 0 for p in modele.poids().values())
    sain = modele.evaluer(SAIN).score
    for nom, valeur in [("ecartsImmobiliers", 1), ("ecartsVehicules", 1), ("ecartsRevenus", 1), ("ecartsParNom", 1),
                        ("patrimoineSurRevenus", 20.0), ("progressionPatrimoine", 2.0), ("depotHorsDelai", True)]:
        assert modele.evaluer({**SAIN, nom: valeur}).score > sain, nom
    un = modele.evaluer({**SAIN, "ecartsImmobiliers": 1}).score
    assert modele.evaluer({**SAIN, "ecartsImmobiliers": 2}).score > un


def test_un_ecart_rattache_par_le_seul_nom_pese_moins_qu_un_ecart_rattache_par_le_cin(modele):
    assert modele.evaluer({**SAIN, "ecartsParNom": 1}).score < modele.evaluer({**SAIN, "ecartsImmobiliers": 1}).score


def test_niveaux_du_score():
    assert [niveau(s) for s in (0, 39, 40, 69, 70, 100)] == ["FAIBLE", "FAIBLE", "MOYEN", "MOYEN", "ELEVE", "ELEVE"]


def test_facteurs_principaux_dans_l_ordre_de_leur_poids(modele):
    e = modele.evaluer({**SAIN, "ecartsImmobiliers": 1, "ecartsVehicules": 1, "ecartsRevenus": 1})
    assert e.niveau == "ELEVE"
    assert {f.code for f in e.facteurs} == {"ECARTS_IMMOBILIERS", "ECARTS_VEHICULES", "ECARTS_REVENUS"}
    assert [f.contribution for f in e.facteurs] == sorted((f.contribution for f in e.facteurs), reverse=True)
    assert 95 <= sum(f.part for f in e.facteurs) <= 100
    assert len(modele.evaluer({**SAIN, "ecartsImmobiliers": 2, "ecartsVehicules": 1, "ecartsRevenus": 1,
                               "progressionPatrimoine": 3.0, "depotHorsDelai": True}).facteurs) == FACTEURS_MAX
    seul = modele.evaluer({**SAIN, "ecartsVehicules": 1})
    assert seul.facteurs[0].code == "ECARTS_VEHICULES" and seul.facteurs[0].valeur == 1


def test_un_profil_sans_ecart_ni_patrimoine_n_a_aucun_facteur(modele):
    e = modele.evaluer({**SAIN, "patrimoineSurRevenus": 0.0})
    assert e.niveau == "FAIBLE"
    assert e.facteurs == ()


def test_une_valeur_hors_du_domaine_d_entrainement_y_est_ramenee(modele):
    assert modele.evaluer({**SAIN, "patrimoineSurRevenus": 60.0}).score == \
        modele.evaluer({**SAIN, "patrimoineSurRevenus": 5000.0}).score
    assert modele.evaluer({**SAIN, "patrimoineSurRevenus": 5000.0}).facteurs[0].valeur == 5000.0


def test_temoins_du_rapprochement_ordonnes_par_leurs_ecarts(modele):
    # Témoins de scripts/donnees-synthetiques.py --temoins (docs/rapprochement.md)
    temoins = {
        "ZZ90001": {**SAIN, "patrimoineSurRevenus": 6.4},
        "ZZ90002": {**SAIN, "ecartsImmobiliers": 1, "patrimoineSurRevenus": 3.8},
        "ZZ90003": {**SAIN, "ecartsVehicules": 1, "patrimoineSurRevenus": 7.8},
        "ZZ90004": {**SAIN, "ecartsRevenus": 1, "patrimoineSurRevenus": 0.0},
        "ZZ90005": {**SAIN, "ecartsParNom": 1, "patrimoineSurRevenus": 6.0},
        "ZZ90006": {**SAIN, "ecartsImmobiliers": 1, "ecartsVehicules": 1, "ecartsRevenus": 1},
    }
    scores = {cin: modele.evaluer(v) for cin, v in temoins.items()}
    assert max(scores, key=lambda c: scores[c].score) == "ZZ90006"
    assert min(scores, key=lambda c: scores[c].score) == "ZZ90001"
    assert scores["ZZ90006"].niveau == "ELEVE"
    assert {scores[c].niveau for c in ("ZZ90002", "ZZ90003", "ZZ90004")} == {"MOYEN"}
    assert {scores[c].niveau for c in ("ZZ90001", "ZZ90005")} == {"FAIBLE"}


# ---------------------------------------------------------------- API

def test_score_par_le_compte_de_service(client):
    r = client.post("/interne/score", json={**SAIN, "ecartsImmobiliers": 1}, headers=basic())
    assert r.status_code == 200
    corps = r.json()
    assert 40 <= corps["score"] < 70 and corps["niveau"] == "MOYEN"
    assert corps["modele"] == "dop-risque-1"
    assert corps["facteurs"][0] == {"code": "ECARTS_IMMOBILIERS", "valeur": 1.0, "part": 100}


@pytest.mark.parametrize("entetes", [{}, basic(mot_de_passe="mauvais-mot-de-passe"), basic(compte="audit-service"),
                                     {"Authorization": "Bearer un.jeton.utilisateur"}])
def test_sans_les_identifiants_du_compte_de_service_401(client, entetes):
    for methode, chemin in (("POST", "/interne/score"), ("GET", "/interne/modele")):
        r = client.request(methode, chemin, json=SAIN, headers=entetes)
        assert r.status_code == 401, (methode, chemin)
        assert r.headers["WWW-Authenticate"].startswith("Basic")


def test_sans_mot_de_passe_configure_les_points_d_entree_internes_sont_fermes(modele):
    for mot_de_passe in (None, "", "trop-court"):
        r = TestClient(creer_app(mot_de_passe, modele)).post("/interne/score", json=SAIN,
                                                               headers=basic(mot_de_passe=mot_de_passe or "x"))
        assert r.status_code == 503


@pytest.mark.parametrize("corps", [
    {**SAIN, "cin": "ZZ90001"},                  # aucune donnée nominative acceptée
    {**SAIN, "ecartsImmobiliers": -1},
    {**SAIN, "patrimoineSurRevenus": -0.5},
    {k: v for k, v in SAIN.items() if k != "depotHorsDelai"},
    {**SAIN, "ecartsVehicules": "beaucoup"},
])
def test_indicateurs_invalides_422(client, corps):
    assert client.post("/interne/score", json=corps, headers=basic()).status_code == 422


def test_fiche_du_modele(client, modele):
    fiche = client.get("/interne/modele", headers=basic()).json()
    assert fiche["version"] == "dop-risque-1"
    assert fiche["auc"] == round(modele.auc, 3)
    assert fiche["seuils"] == {"MOYEN": 40, "ELEVE": 70}
    assert set(fiche["poids"]) == {"ECARTS_IMMOBILIERS", "ECARTS_VEHICULES", "ECARTS_REVENUS", "ECARTS_PAR_NOM",
                                   "PATRIMOINE_SUR_REVENUS", "PROGRESSION_PATRIMOINE", "DEPOT_HORS_DELAI"}
    assert "aucune donnée réelle" in fiche["donnees"]


def test_ni_documentation_interactive_ni_schema_publies(client):
    for chemin in ("/docs", "/redoc", "/openapi.json"):
        assert client.get(chemin).status_code == 404
    assert client.get("/health").json() == {"status": "UP"}
