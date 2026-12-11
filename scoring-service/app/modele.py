"""S34 - Score de risque d'une déclaration (0 à 100), par un modèle entraîné sur des profils synthétiques.
S36 - Facteurs principaux du score.

Démonstrateur académique : aucune donnée réelle. Les profils d'entraînement sont tirés au hasard (graine fixe) et
leur étiquette « dossier à risque » suit des hypothèses d'experts écrites ci-dessous (vérité des données
synthétiques). Le modèle, une régression logistique sur indicateurs standardisés, apprend à pondérer ces indicateurs ;
ses poids restent lisibles, ce qui permet d'expliquer chaque score (S36) :

- contribution d'un indicateur = poids appris x écart de sa valeur à la moyenne des profils (en écarts types) ;
- facteurs principaux = les contributions positives les plus fortes (au plus 3), avec leur part de la hausse.

Les indicateurs sont des nombres, calculés par reconciliation-service à partir de la déclaration, de la précédente
et des écarts du rapprochement (S31) : ni nom, ni CIN, ni catégorie, ni ressort. Un score aide à ordonner les
contrôles (S35) ; il ne vaut pas décision, le magistrat juge chaque dossier.

À terme, les écarts qualifiés par les magistrats (S33 : confirmé ou faux positif) fourniraient de vraies étiquettes
pour réentraîner le modèle.
"""

from __future__ import annotations

from dataclasses import dataclass

import numpy as np
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import roc_auc_score
from sklearn.model_selection import train_test_split
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import StandardScaler

VERSION = "dop-risque-1"
GRAINE = 34
PROFILS = 6000
SEUIL_MOYEN = 40
SEUIL_ELEVE = 70
FACTEURS_MAX = 3
CONTRIBUTION_MIN = 0.05    # en dessous, un indicateur ne compte pas parmi les facteurs (log-odds)


@dataclass(frozen=True)
class Indicateur:
    nom: str        # champ de l'API (camelCase)
    code: str       # code renvoyé avec les facteurs (libellé côté interface)
    minimum: float  # domaine des profils d'entraînement : une valeur est ramenée dans ces bornes
    maximum: float


INDICATEURS = (
    Indicateur("ecartsImmobiliers", "ECARTS_IMMOBILIERS", 0, 5),          # titres fonciers non déclarés (ANCFCC)
    Indicateur("ecartsVehicules", "ECARTS_VEHICULES", 0, 5),              # véhicules non déclarés (NARSA)
    Indicateur("ecartsRevenus", "ECARTS_REVENUS", 0, 1),                  # revenus sous-déclarés (DGI)
    Indicateur("ecartsParNom", "ECARTS_PAR_NOM", 0, 5),                   # écarts rattachés par le seul nom
    Indicateur("patrimoineSurRevenus", "PATRIMOINE_SUR_REVENUS", 0, 60),  # patrimoine / revenus annuels
    Indicateur("progressionPatrimoine", "PROGRESSION_PATRIMOINE", -2, 10),  # hausse / revenus de la période
    Indicateur("depotHorsDelai", "DEPOT_HORS_DELAI", 0, 1),               # 1 : déposée après l'échéance
)


def profils_synthetiques(n: int = PROFILS, graine: int = GRAINE) -> tuple[np.ndarray, np.ndarray]:
    """Profils inventés (colonnes dans l'ordre d'INDICATEURS) et leur étiquette « à risque »."""
    rng = np.random.default_rng(graine)
    immobiliers = np.minimum(rng.poisson(0.15, n), 5).astype(float)
    vehicules = np.minimum(rng.poisson(0.10, n), 5).astype(float)
    revenus = (rng.random(n) < 0.08).astype(float)
    par_nom = (rng.random(n) < 0.05).astype(float)
    patrimoine = np.minimum(rng.lognormal(np.log(4.0), 0.7, n), 60)
    premiere = rng.random(n) < 0.6           # 60 % de premières déclarations : aucune progression mesurable
    hausse = rng.normal(0.25, 0.4, n) + (rng.random(n) < 0.06) * rng.uniform(1.5, 5.0, n)
    progression = np.where(premiere, 0.0, np.clip(hausse, -2, 10))
    hors_delai = (rng.random(n) < 0.10).astype(float)
    # Hypothèses d'experts : un bien, un véhicule ou des revenus que les administrations connaissent et que la
    # déclaration ignore pèsent le plus ; un écart rattaché par le seul nom (homonymie possible) beaucoup moins ;
    # un patrimoine élevé au regard des revenus, une hausse que les revenus de la période n'expliquent pas et un
    # dépôt tardif ajoutent au risque.
    logit = (-3.0 + 2.9 * immobiliers + 2.6 * vehicules + 3.2 * revenus + 1.0 * par_nom
             + 0.08 * (patrimoine - 4.0) + 1.5 * np.maximum(progression - 0.5, 0) + 0.8 * hors_delai
             + rng.normal(0, 0.5, n))
    a_risque = rng.random(n) < 1 / (1 + np.exp(-logit))
    x = np.column_stack([immobiliers, vehicules, revenus, par_nom, patrimoine, progression, hors_delai])
    return x, a_risque


@dataclass(frozen=True)
class Facteur:
    code: str
    valeur: float
    contribution: float
    part: int           # part de la hausse du risque due à ce facteur, en %


@dataclass(frozen=True)
class Evaluation:
    score: int
    niveau: str         # FAIBLE, MOYEN ou ELEVE
    facteurs: tuple[Facteur, ...]


def niveau(score: int) -> str:
    if score >= SEUIL_ELEVE:
        return "ELEVE"
    return "MOYEN" if score >= SEUIL_MOYEN else "FAIBLE"


class ModeleRisque:
    """Régression logistique entraînée à la création (moins d'une seconde), toujours identique pour une graine."""

    def __init__(self, profils: int = PROFILS, graine: int = GRAINE) -> None:
        x, y = profils_synthetiques(profils, graine)
        x_app, x_test, y_app, y_test = train_test_split(x, y, test_size=0.25, random_state=graine, stratify=y)
        self.pipeline = Pipeline([("echelle", StandardScaler()), ("regression", LogisticRegression(max_iter=1000))])
        self.pipeline.fit(x_app, y_app)
        self.auc = float(roc_auc_score(y_test, self.pipeline.predict_proba(x_test)[:, 1]))
        self.profils = profils
        self.taux_a_risque = float(y.mean())
        self._echelle: StandardScaler = self.pipeline.named_steps["echelle"]
        self._poids = self.pipeline.named_steps["regression"].coef_[0]

    def poids(self) -> dict[str, float]:
        """Poids appris par indicateur (log-odds par écart type) : positif, l'indicateur augmente le risque."""
        return {i.code: round(float(p), 3) for i, p in zip(INDICATEURS, self._poids)}

    def evaluer(self, valeurs: dict[str, float]) -> Evaluation:
        x = np.array([[min(max(float(valeurs[i.nom]), i.minimum), i.maximum) for i in INDICATEURS]])
        score = round(100 * float(self.pipeline.predict_proba(x)[0, 1]))
        contributions = self._poids * (x[0] - self._echelle.mean_) / self._echelle.scale_
        hausse = [(i, float(c)) for i, c in enumerate(contributions) if c > CONTRIBUTION_MIN]
        total = sum(c for _, c in hausse)
        principaux = sorted(hausse, key=lambda t: -t[1])[:FACTEURS_MAX]
        facteurs = tuple(Facteur(INDICATEURS[i].code, float(valeurs[INDICATEURS[i].nom]), round(c, 3),
                                 round(100 * c / total)) for i, c in principaux)
        return Evaluation(score, niveau(score), facteurs)
