#!/usr/bin/env python3
"""S63 - Données synthétiques pour la démonstration et les tests de la plateforme DOP.

Charge, par l'API publique (gateway), un jeu de données entièrement fictif :
- des assujettis (liste importée en CSV puis validée par l'autorité de tutelle, S11 et S70) ;
- des comptes déclarants et leurs déclarations initiales, déposées ou laissées en brouillon (S44 à S47) ;
- les dossiers de suivi ouverts par workflow-service à chaque dépôt, puis traités par le magistrat du ressort :
  examen, observation, réponse du déclarant, clôture (S25 à S30) ;
- avec --temoins, six agents témoins du rapprochement (S31 à S33) : leurs déclarations sont construites pour produire
  des écarts connus des connecteurs simulés de reconciliation-service (DGI, ANCFCC, NARSA), et le script vérifie le
  nombre d'écarts de chacun, puis son score de risque (S34 : le plus élevé pour le témoin aux 3 écarts, le plus faible
  pour le témoin sans écart) ; leurs dossiers restent ouverts, pour la démonstration de l'examen des écarts et du tri
  des dossiers par risque (S35).

Passer par l'API, et non par la base, applique toutes les règles métier : validations, chiffrement des
déclarations, événements RabbitMQ, journal d'audit. Aucune donnée réelle : noms tirés de listes de prénoms et de
noms courants, CIN au préfixe fictif « ZZ », courriels du domaine réservé « dop-demo.test » (RFC 6761 : aucun
message ne peut partir vers une vraie boîte), organismes et adresses de démonstration. La même --graine redonne les
mêmes personnes : une nouvelle exécution met la liste à jour et reprend là où la précédente s'est arrêtée.

Usage (plateforme démarrée, voir docs/donnees-synthetiques.md) :
    python3 scripts/donnees-synthetiques.py --env-file .env
    python3 scripts/donnees-synthetiques.py --env-file .env --assujettis 200 --graine 7
    python3 scripts/donnees-synthetiques.py --env-file .env --temoins

Seule bibliothèque utilisée : celle de Python (3.10 ou plus).
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import hmac
import ipaddress
import json
import os
import random
import secrets
import ssl
import struct
import sys
import time
import unicodedata
import urllib.error
import urllib.parse
import urllib.request
import uuid
from collections import Counter
from dataclasses import dataclass
from datetime import date, timedelta
from pathlib import Path

DOMAINE = "dop-demo.test"
# S57 : la gateway ne parle que HTTPS (TLS 1.3) ; autorité de test copiée par scripts/tls-ca.sh (voir docs/tls.md)
AUTORITE_PAR_DEFAUT = Path(__file__).resolve().parent.parent / "infra" / "tls" / "ca.crt"
PREFIXE_CIN = "ZZ"
RESSORTS = ["COUR_DES_COMPTES", "CRC_RABAT", "CRC_CASABLANCA", "CRC_FES", "CRC_MARRAKECH"]
POIDS_RESSORTS = [10, 30, 30, 15, 15]
# catégorie (S69) : poids, fonctions, organismes ({n} : numéro tiré au sort)
CATEGORIES = {
    "FONCTIONNAIRE_ETAT": (40, ["Chef de service", "Directeur régional", "Ingénieur en chef", "Inspecteur"],
                           ["Ministère de démonstration {n}", "Direction régionale fictive {n}"]),
    "AGENT_ETABLISSEMENT_PUBLIC": (20, ["Directeur administratif", "Chef de division", "Responsable des achats"],
                                   ["Office public de démonstration {n}", "Agence fictive {n}"]),
    "AGENT_COLLECTIVITE_TERRITORIALE": (15, ["Directeur des services", "Chef de service technique"],
                                        ["Commune de Démo-Ville {n}", "Conseil provincial fictif {n}"]),
    "ELU_COLLECTIVITE_TERRITORIALE": (15, ["Président du conseil", "Vice-président"],
                                      ["Commune de Démo-Ville {n}", "Conseil régional fictif {n}"]),
    "ELU_CHAMBRE_PROFESSIONNELLE": (10, ["Président de chambre", "Trésorier"],
                                    ["Chambre professionnelle fictive {n}"]),
}
PRENOMS = ["Amine", "Sara", "Youssef", "Imane", "Omar", "Nadia", "Karim", "Salma", "Mehdi", "Hind", "Hamza", "Leila",
           "Rachid", "Khadija", "Anas", "Meryem", "Hicham", "Zineb", "Adil", "Ghita", "Tarik", "Houda", "Reda", "Asmae"]
NOMS = ["Alaoui", "Bennani", "Tazi", "Idrissi", "Berrada", "Chraibi", "Fassi", "Lahlou", "Amrani", "Squalli",
        "Benjelloun", "Kettani", "Ouazzani", "Sebti", "Naciri", "Hajji", "Zniber", "Bouzidi", "Mansouri", "Kabbaj"]
VILLES = ["Rabat", "Casablanca", "Fès", "Marrakech", "Tanger", "Agadir", "Meknès", "Oujda"]

# Situation tirée pour chaque agent : sans compte, compte seul, brouillon, déclaration déposée.
SCENARIOS = [("sans-compte", 10), ("compte", 10), ("brouillon", 20), ("depot", 60)]
# Suite donnée à un dossier neuf par le magistrat de son ressort.
SUITES = [("ouvert", 30), ("examen", 20), ("observation", 20), ("reponse", 15), ("cloture", 15)]
OBSERVATIONS = [
    "Merci de justifier l'origine des fonds ayant servi à l'acquisition du bien immobilier.",
    "Le revenu foncier déclaré paraît faible au regard du bien loué : merci de le préciser.",
    "Merci de joindre le dernier relevé du compte bancaire déclaré.",
]
# Jeton d'accès valable 15 min (auth-service) : renouvelé au-delà de 10 min, pour les gros volumes.
JETON_DUREE_MAX = 600
# S31 : témoins du rapprochement, tous du ressort CRC_RABAT. Leurs CIN (« ZZ » et 5 chiffres, jamais tirés par
# generer_agents, qui en met 6) figurent dans les données des connecteurs simulés de reconciliation-service
# (src/main/resources/simulations/) ; chaque déclaration est construite pour produire le nombre d'écarts indiqué.
# immobiliers : (adresse, superficie en m², valeur) ; vehicules : (désignation, valeur estimée).
TEMOINS = [
    {"cin": "ZZ90001", "prenom": "Nadia", "nom": "Alaoui", "ecarts": 0,
     "situation": "conforme : appartement, véhicule et revenus déclarés", "revenus": 195_000,
     "immobiliers": [("Résidence Al Andalous, appartement 12, Agdal, Rabat", 118, 1_150_000)],
     "vehicules": [("Dacia Logan, immatriculée 12345-A-1", 90_000)]},
    {"cin": "ZZ90002", "prenom": "Imane", "nom": "Tazi", "ecarts": 1,
     "situation": "terrain de Témara non déclaré (ANCFCC)", "revenus": 255_000,
     "immobiliers": [("Avenue de France, Agdal, Rabat", 95, 980_000)], "vehicules": []},
    {"cin": "ZZ90003", "prenom": "Omar", "nom": "Berrada", "ecarts": 1,
     "situation": "Toyota Land Cruiser non déclaré (NARSA)", "revenus": 315_000,
     "immobiliers": [("Quartier Californie, Casablanca", 160, 2_400_000)],
     "vehicules": [("Renault Clio (2018)", 70_000)]},
    {"cin": "ZZ90004", "prenom": "Karim", "nom": "Chraibi", "ecarts": 1,
     "situation": "revenus sous-déclarés (DGI)", "revenus": 300_000, "immobiliers": [], "vehicules": []},
    {"cin": "ZZ90005", "prenom": "Soufiane", "nom": "Errami", "ecarts": 1,
     "situation": "homonyme : villa de Kénitra d'un titre foncier sans CIN (faux positif attendu)", "revenus": 215_000,
     "immobiliers": [("Hay Riad, secteur 9, Rabat", 100, 1_300_000)], "vehicules": []},
    {"cin": "ZZ90006", "prenom": "Hicham", "nom": "Lahlou", "ecarts": 3,
     "situation": "villa de Témara (ANCFCC), Mercedes-Benz Classe G (NARSA) et revenus (DGI) non déclarés",
     "revenus": 400_000, "immobiliers": [("Hay Riad, secteur 12, Rabat", 110, 1_600_000)], "vehicules": []},
]


def sans_accents(texte: str) -> str:
    return unicodedata.normalize("NFKD", texte).encode("ascii", "ignore").decode().lower().replace(" ", "-")


def tirer(rng: random.Random, choix: list[tuple[str, int]]) -> str:
    return rng.choices([c for c, _ in choix], weights=[p for _, p in choix])[0]


# ---------------------------------------------------------------- TOTP (RFC 6238, comme auth-service)

def code_totp(secret: str, instant: float | None = None) -> str:
    cle = base64.b32decode(secret.upper() + "=" * (-len(secret) % 8))
    pas = int((time.time() if instant is None else instant) // 30)
    empreinte = hmac.new(cle, struct.pack(">Q", pas), hashlib.sha1).digest()
    decalage = empreinte[-1] & 15
    return f"{(struct.unpack('>I', empreinte[decalage:decalage + 4])[0] & 0x7FFFFFFF) % 1_000_000:06d}"


# ---------------------------------------------------------------- client HTTP

class ErreurApi(Exception):
    def __init__(self, methode: str, chemin: str, statut: int, corps: object):
        super().__init__(f"{methode} {chemin} : HTTP {statut} {json.dumps(corps, ensure_ascii=False)[:300]}")
        self.statut = statut
        self.corps = corps


class Api:
    """Appels JSON à la gateway, sous le débit du rate limiting (10 requêtes/s par IP).

    Réessaie les erreurs passagères (429 du rate limiting, 502/503/504 d'un service qui redémarre, connexion
    refusée), jamais un verrouillage long (429 avec Retry-After de plus d'une minute : MFA bloqué 15 min).
    """

    TENTATIVES = 8

    def __init__(self, base: str, debit: float, contexte_tls: ssl.SSLContext | None = None):
        self.base = base.rstrip("/")
        self.intervalle = 1.0 / debit
        self.dernier = 0.0
        self.requetes = 0
        gestionnaires: list[urllib.request.BaseHandler] = [urllib.request.HTTPSHandler(context=contexte_tls)]
        if hote_local(self.base):      # plateforme locale : jamais via le proxy HTTP de l'environnement
            gestionnaires.append(urllib.request.ProxyHandler({}))
        self.ouvrir = urllib.request.build_opener(*gestionnaires).open

    def appel(self, methode: str, chemin: str, corps: object = None, jeton: str | None = None,
              multipart: tuple[str, str, bytes] | None = None, attendus: tuple[int, ...] = (200, 201, 204)):
        entetes = {"Accept": "application/json"}
        donnees = None
        if jeton:
            entetes["Authorization"] = f"Bearer {jeton}"
        if multipart:
            champ, nom, contenu = multipart
            frontiere = uuid.uuid4().hex
            entetes["Content-Type"] = f"multipart/form-data; boundary={frontiere}"
            donnees = (f"--{frontiere}\r\nContent-Disposition: form-data; name=\"{champ}\"; filename=\"{nom}\"\r\n"
                       f"Content-Type: text/csv\r\n\r\n").encode() + contenu + f"\r\n--{frontiere}--\r\n".encode()
        elif corps is not None:
            entetes["Content-Type"] = "application/json"
            donnees = json.dumps(corps).encode()
        for tentative in range(self.TENTATIVES):
            derniere = tentative == self.TENTATIVES - 1
            attente = self.dernier + self.intervalle - time.monotonic()
            if attente > 0:
                time.sleep(attente)
            self.dernier = time.monotonic()
            self.requetes += 1
            requete = urllib.request.Request(self.base + chemin, data=donnees, headers=entetes, method=methode)
            reessayer_apres = None
            try:
                with self.ouvrir(requete, timeout=30) as reponse:
                    statut, brut = reponse.status, reponse.read()
            except urllib.error.HTTPError as erreur:
                statut, brut = erreur.code, erreur.read()
                reessayer_apres = erreur.headers.get("Retry-After")
            except (urllib.error.URLError, TimeoutError, ConnectionError) as erreur:
                raison = getattr(erreur, "reason", None)
                if isinstance(raison, ssl.SSLCertVerificationError):     # S57 : inutile de réessayer
                    raise SystemExit(f"certificat de la gateway refusé ({raison.verify_message}) : autorité de test "
                                     "à jour ? relancer scripts/tls-ca.sh (voir docs/tls.md)") from erreur
                if derniere:
                    raise SystemExit(f"API injoignable ({self.base}) : {erreur}") from erreur
                time.sleep(1 + tentative)
                continue
            try:
                lu = json.loads(brut) if brut else None
            except ValueError:
                lu = brut.decode(errors="replace")
            passagere = statut in (502, 503, 504) or (
                statut == 429 and not (reessayer_apres and reessayer_apres.isdigit() and int(reessayer_apres) > 60))
            if passagere and not derniere and statut not in attendus:
                time.sleep(0.5 * 2 ** min(tentative, 4))
                continue
            if statut not in attendus:
                raise ErreurApi(methode, chemin, statut, lu)
            return statut, lu
        raise AssertionError("inatteignable")


# ---------------------------------------------------------------- comptes

@dataclass
class Compte:
    email: str
    role: str
    mot_de_passe: str
    ressort: str | None = None
    secret_totp: str | None = None
    definitif: str | None = None    # mot de passe choisi si le serveur demande de changer le provisoire (S48)
    jeton: str | None = None
    obtenu: float = 0.0


class Comptes:
    def __init__(self, api: Api):
        self.api = api
        self.derniers_codes: dict[str, str] = {}
        self.utilisateurs: dict[str, dict] | None = None    # GET /auth/users, lu une fois puis gardé

    def _code(self, secret: str, refuse: bool = False) -> str:
        """Code du pas de 30 s courant. Un code déjà utilisé est refusé (rejeu) : on attend alors le pas suivant."""
        code = code_totp(secret)
        if refuse or self.derniers_codes.get(secret) == code:
            time.sleep(31 - time.time() % 30)
            code = code_totp(secret)
        self.derniers_codes[secret] = code
        return code

    def connecter(self, compte: Compte, fichier_totp: Path | None = None) -> str:
        """Connexion complète : mot de passe provisoire à changer (S48), enrôlement MFA (S64) ou code TOTP."""
        _, r = self.api.appel("POST", "/auth/login", {"email": compte.email, "password": compte.mot_de_passe})
        for _ in range(4):
            if r.get("accessToken"):
                compte.jeton, compte.obtenu = r["accessToken"], time.monotonic()
                return compte.jeton
            jeton_mfa = r.get("mfaToken")
            if r.get("passwordChangeRequired"):
                compte.mot_de_passe = compte.definitif or mot_de_passe()
                _, r = self.api.appel("POST", "/auth/mot-de-passe/initial",
                                      {"mfaToken": jeton_mfa, "nouveauMotDePasse": compte.mot_de_passe})
            elif r.get("mfaSetupRequired"):
                _, s = self.api.appel("POST", "/auth/mfa/enrolement", {"mfaToken": jeton_mfa})
                compte.secret_totp = s["secret"]
                if fichier_totp:
                    garder_secret(fichier_totp, compte.secret_totp)
                _, r = self.api.appel("POST", "/auth/mfa/enrolement/activation",
                                      {"mfaToken": jeton_mfa, "code": self._code(compte.secret_totp)})
            elif r.get("mfaRequired"):
                if not compte.secret_totp:
                    raise SystemExit(
                        f"{compte.email} a déjà activé la double authentification ailleurs (téléphone) : donnez son "
                        f"secret TOTP dans DOP_ADMIN_TOTP_SECRET, ou dans le fichier {fichier_totp}.")
                r = self._verifier(compte, jeton_mfa)
            else:
                break
        # jamais le contenu de la réponse : il peut porter un jeton
        raise SystemExit(f"connexion de {compte.email} impossible : réponse inattendue (champs {sorted(r)})")

    def _verifier(self, compte: Compte, jeton_mfa: str) -> dict:
        """Code TOTP. Refusé une fois (code du même pas déjà utilisé, par le test de fumée par exemple) : pas suivant."""
        corps = {"mfaToken": jeton_mfa, "code": self._code(compte.secret_totp)}
        statut, r = self.api.appel("POST", "/auth/mfa/verify", corps, attendus=(200, 401))
        if statut == 200:
            return r
        corps["code"] = self._code(compte.secret_totp, refuse=True)
        statut, r = self.api.appel("POST", "/auth/mfa/verify", corps, attendus=(200, 401))
        if statut == 401:
            raise SystemExit(f"code TOTP de {compte.email} refusé deux fois : le secret ne correspond plus à ce "
                             f"compte (base recréée ?). Donnez le bon secret dans DOP_ADMIN_TOTP_SECRET.")
        return r

    def jeton(self, compte: Compte) -> str:
        """Jeton d'accès encore valable : nouvelle connexion au-delà de 10 min."""
        if not compte.jeton or time.monotonic() - compte.obtenu > JETON_DUREE_MAX:
            self.connecter(compte)
        return compte.jeton

    def compte_demo(self, admin: Compte, email: str, role: str, ressort: str | None = None) -> Compte:
        """Compte de démonstration créé par l'administrateur, ou repris (mot de passe et MFA réinitialisés)."""
        statut, r = self.api.appel("POST", "/auth/users", {"email": email, "role": role, "ressort": ressort},
                                   jeton=self.jeton(admin), attendus=(201, 409))
        if statut == 409:
            r = self.reinitialiser(admin, email)
        compte = Compte(email, role, r["motDePasseProvisoire"], ressort)
        self.connecter(compte)
        return compte

    def reinitialiser(self, admin: Compte, email: str) -> dict:
        """Compte d'une exécution précédente : réactivé, nouveau mot de passe provisoire, MFA à refaire."""
        if not email.endswith("@" + DOMAINE):
            raise SystemExit(f"refus de modifier {email} : seuls les comptes @{DOMAINE} sont gérés par ce script")
        if self.utilisateurs is None or email not in self.utilisateurs:
            _, liste = self.api.appel("GET", "/auth/users", jeton=self.jeton(admin))
            self.utilisateurs = {u["email"]: u for u in liste}
        u = self.utilisateurs.get(email)
        if u is None:
            raise SystemExit(f"{email} existe déjà mais n'apparaît pas dans la liste des comptes de l'administrateur")
        if u.get("actif") is False:
            self.api.appel("PUT", f"/auth/users/{u['id']}/statut", {"actif": True}, jeton=self.jeton(admin))
        if u.get("mfaActif"):
            self.api.appel("DELETE", f"/auth/users/{u['id']}/mfa", jeton=self.jeton(admin))
        _, r = self.api.appel("PUT", f"/auth/users/{u['id']}/mot-de-passe", jeton=self.jeton(admin))
        return r


def mot_de_passe() -> str:
    return "Demo-" + secrets.token_urlsafe(12) + "-9a"


def garder_secret(fichier: Path, secret: str) -> None:
    fichier.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    fichier.touch(mode=0o600)
    fichier.chmod(0o600)
    fichier.write_text(secret + "\n", encoding="utf-8")


# ---------------------------------------------------------------- génération

@dataclass
class Agent:
    cin: str
    nom: str
    prenom: str
    email: str
    fonction: str
    organisme: str
    entree: date
    categorie: str
    ressort: str
    scenario: str
    compte: Compte | None = None
    declaration_id: int | None = None
    numero_depot: str | None = None
    dossier: str | None = None      # statut du dossier de suivi
    dossier_id: int | None = None
    temoin: dict | None = None      # S31 : témoin du rapprochement (TEMOINS)


def generer_agents(rng: random.Random, nombre: int, graine: int, aujourdhui: date) -> list[Agent]:
    agents = []
    lot = graine % 100
    for i in range(nombre):
        prenom, nom = rng.choice(PRENOMS), rng.choice(NOMS)
        categorie = rng.choices(list(CATEGORIES), weights=[c[0] for c in CATEGORIES.values()])[0]
        _, fonctions, organismes = CATEGORIES[categorie]
        agents.append(Agent(
            cin=f"{PREFIXE_CIN}{lot:02d}{i + 1:04d}",
            nom=nom, prenom=prenom,
            email=f"{sans_accents(prenom)}.{sans_accents(nom)}.{lot:02d}{i + 1:04d}@{DOMAINE}",
            fonction=rng.choice(fonctions),
            organisme=rng.choice(organismes).format(n=rng.randint(1, 9)),
            # de 20 jours à 2 ans et demi : échéances dépassées, proches ou lointaines (S13, S47)
            entree=aujourdhui - timedelta(days=rng.randint(20, 900)),
            categorie=categorie,
            ressort=rng.choices(RESSORTS, weights=POIDS_RESSORTS)[0],
            scenario=tirer(rng, SCENARIOS)))
    return agents


def generer_temoins(aujourdhui: date) -> list[Agent]:
    """S31 : témoins du rapprochement (TEMOINS), sans tirage au sort : déclaration déposée, ressort CRC_RABAT."""
    return [Agent(cin=t["cin"], nom=t["nom"], prenom=t["prenom"],
                  email=f"{sans_accents(t['prenom'])}.{sans_accents(t['nom'])}.temoin@{DOMAINE}",
                  fonction="Directeur régional", organisme="Ministère de démonstration 1",
                  entree=aujourdhui - timedelta(days=200), categorie="FONCTIONNAIRE_ETAT", ressort="CRC_RABAT",
                  scenario="depot", temoin=t) for t in TEMOINS]


def csv_liste(agents: list[Agent]) -> bytes:
    """Fichier CSV de la liste (format S11 : séparateur « ; » et marque UTF-8, comme un export Excel)."""
    lignes = ["cin;nom;prenom;email;fonction;organisme;date_entree_fonction;categorie;ressort"]
    lignes += [";".join([a.cin, a.nom, a.prenom, a.email, a.fonction, a.organisme, a.entree.strftime("%d/%m/%Y"),
                         a.categorie, a.ressort]) for a in agents]
    return ("﻿" + "\n".join(lignes) + "\n").encode("utf-8")


def remplir(api: Api, rng: random.Random, agent: Agent, jeton: str, aujourdhui: date) -> None:
    """Sections de la déclaration : revenus (au moins un, S17), biens, conjoint et enfants mineurs."""
    d = agent.declaration_id
    api.appel("POST", f"/declarations/{d}/revenus", {"categorie": "TRAITEMENT_SALAIRE", "source": agent.organisme,
              "montantAnnuel": rng.randrange(90_000, 720_000, 500)}, jeton=jeton)
    if rng.random() < 0.35:
        api.appel("POST", f"/declarations/{d}/revenus", {"categorie": "REVENU_FONCIER",
                  "source": "Location d'un appartement (démonstration)",
                  "montantAnnuel": rng.randrange(24_000, 120_000, 1_000)}, jeton=jeton)
    for k in range(rng.choices([0, 1, 2], weights=[30, 50, 20])[0]):
        api.appel("POST", f"/declarations/{d}/biens-immobiliers", {
            "adresse": f"Lot {rng.randint(1, 400)}, lotissement Démo {k + 1}, {rng.choice(VILLES)}",
            "superficie": rng.randrange(60, 400), "valeur": rng.randrange(400_000, 4_000_000, 10_000),
            "modeAcquisition": rng.choice(["ACHAT", "ACHAT", "HERITAGE", "DONATION"])}, jeton=jeton)
    mobiliers = [("VEHICULE", f"Véhicule de tourisme ({rng.randint(2012, 2025)})", 60_000, 450_000),
                 ("COMPTE_BANCAIRE", "Compte courant, Banque de démonstration", 5_000, 400_000),
                 ("VALEURS_MOBILIERES", "Portefeuille d'actions (démonstration)", 10_000, 900_000)]
    for categorie, designation, minimum, maximum in rng.sample(mobiliers, rng.randint(0, 3)):
        api.appel("POST", f"/declarations/{d}/biens-mobiliers", {
            "categorie": categorie, "designation": designation,
            "valeurEstimee": rng.randrange(minimum, maximum, 1_000)}, jeton=jeton)
    if rng.random() < 0.7:
        api.appel("POST", f"/declarations/{d}/beneficiaires", {
            "lienParente": "CONJOINT", "nom": agent.nom, "prenom": rng.choice(PRENOMS),
            "dateNaissance": (aujourdhui - timedelta(days=rng.randint(25 * 365, 60 * 365))).isoformat()}, jeton=jeton)
        for _ in range(rng.choices([0, 1, 2, 3], weights=[25, 35, 30, 10])[0]):
            api.appel("POST", f"/declarations/{d}/beneficiaires", {
                "lienParente": "ENFANT_MINEUR", "nom": agent.nom, "prenom": rng.choice(PRENOMS),
                "dateNaissance": (aujourdhui - timedelta(days=rng.randint(200, 17 * 365))).isoformat()}, jeton=jeton)


def remplir_temoin(api: Api, agent: Agent, jeton: str) -> None:
    """S31 : déclaration d'un témoin, fixée par TEMOINS (un revenu, ses biens immobiliers et ses véhicules)."""
    t, d = agent.temoin, agent.declaration_id
    api.appel("POST", f"/declarations/{d}/revenus", {"categorie": "TRAITEMENT_SALAIRE", "source": agent.organisme,
              "montantAnnuel": t["revenus"]}, jeton=jeton)
    for adresse, superficie, valeur in t["immobiliers"]:
        api.appel("POST", f"/declarations/{d}/biens-immobiliers", {"adresse": adresse, "superficie": superficie,
                  "valeur": valeur, "modeAcquisition": "ACHAT"}, jeton=jeton)
    for designation, valeur in t["vehicules"]:
        api.appel("POST", f"/declarations/{d}/biens-mobiliers", {"categorie": "VEHICULE",
                  "designation": designation, "valeurEstimee": valeur}, jeton=jeton)


def declarer(api: Api, comptes: Comptes, rng: random.Random, agent: Agent, mdp: str, admin: Compte,
             aujourdhui: date) -> None:
    """Compte du déclarant, puis sa déclaration initiale selon son scénario. Reprend une exécution interrompue."""
    statut, _ = api.appel("POST", "/auth/register", {"email": agent.email, "password": mdp}, attendus=(201, 409))
    agent.compte = Compte(agent.email, "DECLARANT", mdp, definitif=mdp)
    if statut == 409:
        # Agent d'une exécution précédente (même graine) : l'administrateur lui donne un mot de passe provisoire,
        # remplacé à la connexion par le mot de passe commun de cette exécution.
        agent.compte.mot_de_passe = comptes.reinitialiser(admin, agent.email)["motDePasseProvisoire"]
    comptes.connecter(agent.compte)
    if agent.scenario == "compte":
        return
    jeton = comptes.jeton(agent.compte)
    _, existantes = api.appel("GET", "/declarations", jeton=jeton)
    d = next((x for x in existantes if x["type"] == "INITIALE"), None)
    if d is None:
        _, d = api.appel("POST", "/declarations", {"type": "INITIALE"}, jeton=jeton)
    agent.declaration_id = d["id"]
    if d["statut"] == "BROUILLON":
        if d.get("anneeReference") is None:
            _, d = api.appel("PATCH", f"/declarations/{d['id']}/brouillon",
                             {"anneeReference": agent.entree.year, "version": d["version"],
                              "observations": "Déclaration de démonstration (données synthétiques)."}, jeton=jeton)
        _, section = api.appel("GET", f"/declarations/{d['id']}/revenus", jeton=jeton)   # {annee, revenus, total}
        if not section["revenus"] and agent.temoin:
            remplir_temoin(api, agent, jeton)
        elif not section["revenus"]:
            remplir(api, rng, agent, jeton, aujourdhui)
        if agent.scenario == "depot":
            _, d = api.appel("GET", f"/declarations/{d['id']}", jeton=jeton)    # version après les sections
            _, d = api.appel("POST", f"/declarations/{d['id']}/soumission",
                             {"attestationSurLHonneur": True, "version": d["version"]}, jeton=jeton)
    agent.numero_depot = d.get("numeroDepot")


def traiter_dossiers(api: Api, comptes: Comptes, rng: random.Random, magistrats: dict[str, Compte],
                     agents: list[Agent], attente_max: int) -> None:
    """Attend les dossiers ouverts par les dépôts (RabbitMQ), puis donne à chaque dossier neuf une suite tirée au sort."""
    deposes = {a.declaration_id: a for a in agents if a.numero_depot}
    dossiers: dict[int, tuple[dict, Compte]] = {}
    limite = time.monotonic() + attente_max
    while True:
        for juge in magistrats.values():
            page = 0
            while True:
                _, p = api.appel("GET", f"/workflow/dossiers?taille=100&page={page}", jeton=comptes.jeton(juge))
                for resume in p["dossiers"]:
                    if resume["declarationId"] in deposes:
                        dossiers[resume["declarationId"]] = (resume, juge)
                page += 1
                if page * 100 >= p["total"]:
                    break
        if len(dossiers) == len(deposes) or time.monotonic() > limite:
            break
        time.sleep(2)
    manquants = [a.numero_depot for d, a in deposes.items() if d not in dossiers]
    if manquants:
        raise SystemExit(f"{len(manquants)} dépôt(s) sans dossier de suivi après {attente_max} s : {manquants[:5]}")

    for declaration_id, (resume, juge) in sorted(dossiers.items()):
        agent, statut, dossier_id = deposes[declaration_id], resume["statut"], resume["id"]
        agent.dossier_id = dossier_id
        # Dossier neuf ; ceux d'une exécution précédente gardent leur suite. Ceux des témoins du rapprochement restent
        # ouverts : le magistrat ouvre l'examen puis qualifie chaque écart en démonstration (S33).
        if statut == "OUVERT" and agent.temoin is None:
            suite = tirer(rng, SUITES)
            if suite != "ouvert":
                api.appel("POST", f"/workflow/dossiers/{dossier_id}/examen", jeton=comptes.jeton(juge))
                statut = "EN_EXAMEN"
            if suite in ("observation", "reponse"):
                _, dossier = api.appel("POST", f"/workflow/dossiers/{dossier_id}/observations",
                                       {"texte": rng.choice(OBSERVATIONS)}, jeton=comptes.jeton(juge))
                statut = "OBSERVATION_EMISE"
                if suite == "reponse":
                    observation = dossier["observations"][-1]["id"]
                    api.appel("POST", f"/workflow/mes-dossiers/{dossier_id}/observations/{observation}/reponse",
                              {"texte": "Réponse de démonstration : justificatifs ajoutés à la déclaration."},
                              jeton=comptes.jeton(agent.compte))
                    statut = "REPONSE_RECUE"
            if suite == "cloture":
                api.appel("POST", f"/workflow/dossiers/{dossier_id}/cloture",
                          {"motif": "Déclaration examinée : aucune observation (démonstration)."},
                          jeton=comptes.jeton(juge))
                statut = "CLOTURE"
        agent.dossier = statut


# S34 : témoins dont le score de risque doit être le plus élevé (3 écarts) et le plus faible (aucun écart)
TEMOIN_RISQUE_MAX = "ZZ90006"
TEMOIN_RISQUE_MIN = "ZZ90001"


def verifier_rapprochements(api: Api, comptes: Comptes, magistrats: dict[str, Compte], temoins: list[Agent],
                            attente_max: int) -> tuple[int, dict[str, int]]:
    """S31 : attend le rapprochement de chaque témoin (RabbitMQ puis reconciliation-service) et compte ses écarts.
    S34 : vérifie aussi son score de risque (0 à 100) ; renvoie le total des écarts et les scores par CIN."""
    obtenus: dict[str, int] = {}
    scores: dict[str, int | None] = {}
    limite = time.monotonic() + attente_max
    while True:
        for agent in temoins:
            if agent.cin not in obtenus:
                _, r = api.appel("GET", f"/workflow/dossiers/{agent.dossier_id}/rapprochement",
                                 jeton=comptes.jeton(magistrats[agent.ressort]))
                if r["effectue"]:
                    obtenus[agent.cin] = r["nombreEcarts"]
                    risque = r.get("risque") or {}
                    score = risque.get("score")
                    scores[agent.cin] = score if isinstance(score, int) and 0 <= score <= 100 else None
        if len(obtenus) == len(temoins) or time.monotonic() > limite:
            break
        time.sleep(2)
    erreurs = [f"{a.cin} ({a.numero_depot}) : " + (f"{obtenus[a.cin]} écart(s) au lieu de {a.temoin['ecarts']}"
                                                   if a.cin in obtenus else f"aucun rapprochement après {attente_max} s")
               for a in temoins if obtenus.get(a.cin) != a.temoin["ecarts"]]
    if erreurs:
        raise SystemExit("rapprochement des témoins (S31) : " + " ; ".join(erreurs))
    sans_score = [f"{a.cin} ({a.numero_depot})" for a in temoins if scores.get(a.cin) is None]
    if sans_score:
        raise SystemExit("score de risque des témoins (S34) : absent ou hors de 0 à 100 pour " + ", ".join(sans_score))
    notes = {cin: s for cin, s in scores.items() if s is not None}
    if TEMOIN_RISQUE_MAX in notes and TEMOIN_RISQUE_MIN in notes and not (
            notes[TEMOIN_RISQUE_MAX] == max(notes.values()) and notes[TEMOIN_RISQUE_MIN] == min(notes.values())
            and notes[TEMOIN_RISQUE_MAX] > notes[TEMOIN_RISQUE_MIN]):
        raise SystemExit(f"score de risque des témoins (S34) : {TEMOIN_RISQUE_MAX} (3 écarts) devrait avoir le plus "
                         f"élevé et {TEMOIN_RISQUE_MIN} (aucun écart) le plus faible ; obtenus : "
                         + ", ".join(f"{cin} {s}" for cin, s in sorted(notes.items())))
    return sum(obtenus.values()), notes


# ---------------------------------------------------------------- entrée

def lire_env(fichier: str | None) -> dict[str, str]:
    """Variables DOP_ADMIN_* d'un fichier .env (CLE=valeur), sans rien exécuter ; l'environnement l'emporte."""
    valeurs: dict[str, str] = {}
    if fichier:
        for ligne in Path(fichier).read_text(encoding="utf-8").splitlines():
            cle, sep, valeur = ligne.strip().partition("=")
            if sep and cle.startswith("DOP_ADMIN_"):
                valeurs[cle] = valeur.strip().strip('"').strip("'")
    valeurs.update({k: v for k, v in os.environ.items() if k.startswith("DOP_ADMIN_") and v})
    return valeurs


def hote_local(url: str) -> bool:
    """Plateforme de développement ou de test : localhost, *.localhost, *.test ou adresse de bouclage."""
    hote = urllib.parse.urlparse(url).hostname or ""
    if hote == "localhost" or hote.endswith((".localhost", ".test")):
        return True
    try:
        return ipaddress.ip_address(hote).is_loopback
    except ValueError:
        return False


def situation(agent: Agent) -> str:
    if agent.numero_depot:
        return f"déposée ({agent.numero_depot}), dossier {agent.dossier or '?'}"
    return "brouillon" if agent.declaration_id else "compte seul"


def ecrire_comptes(fichier: Path, api: str, graine: int, comptes: list[Compte], mdp_declarants: str,
                   agents: list[Agent]) -> None:
    """Fichier personnel des comptes de démonstration (mots de passe, secrets TOTP), lisible par vous seul."""
    lignes = [f"# Comptes de démonstration DOP (données synthétiques, graine {graine})", "",
              f"API : {api}. Fichier personnel, hors du dépôt Git : ne pas le partager.", "",
              "| Rôle | E-mail | Mot de passe | Secret TOTP (application d'authentification) |", "|---|---|---|---|"]
    lignes += [f"| {c.role} | {c.email} | {c.mot_de_passe} | {c.secret_totp or '-'} |" for c in comptes]
    declarants = [a for a in agents if a.compte]
    lignes += ["", f"## Déclarants ({len(declarants)})", "",
               f"Mot de passe commun : `{mdp_declarants}` (sans double authentification).", "",
               "| E-mail | Ressort | Déclaration initiale |", "|---|---|---|"]
    lignes += [f"| {a.email} | {a.ressort} | {situation(a)} |" for a in declarants]
    temoins = [a for a in agents if a.temoin]
    if temoins:
        lignes += ["", f"## Témoins du rapprochement ({len(temoins)}, ressort CRC_RABAT)", "",
                   "Dossiers laissés ouverts : le magistrat ouvre l'examen, puis qualifie chaque écart (S33).", "",
                   "| E-mail | CIN | Écarts attendus | Situation |", "|---|---|---|---|"]
        lignes += [f"| {a.email} | {a.cin} | {a.temoin['ecarts']} | {a.temoin['situation']} |" for a in temoins]
    fichier.parent.mkdir(parents=True, exist_ok=True, mode=0o700)
    fichier.touch(mode=0o600)
    fichier.chmod(0o600)
    fichier.write_text("\n".join(lignes) + "\n", encoding="utf-8")


def arguments(argv: list[str] | None = None) -> argparse.Namespace:
    etat = Path(os.environ.get("XDG_STATE_HOME") or Path.home() / ".local" / "state")
    p = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    p.add_argument("--api", default="https://localhost:8443", help="URL de la gateway (défaut : %(default)s)")
    p.add_argument("--assujettis", type=int, default=40, help="nombre d'agents à générer, 1 à 2000 (défaut : %(default)s)")
    p.add_argument("--graine", type=int, default=2026, help="graine du tirage : même graine, mêmes personnes")
    p.add_argument("--env-file", help="fichier .env où lire DOP_ADMIN_EMAIL et DOP_ADMIN_PASSWORD (rien d'autre)")
    p.add_argument("--sortie", type=Path, default=etat / "dop-demo" / "comptes.md",
                   help="fichier des comptes créés, hors du dépôt (défaut : %(default)s)")
    p.add_argument("--debit", type=float, default=8.0, help="requêtes par seconde, 10 au plus (rate limiting)")
    p.add_argument("--attente-dossiers", type=int, default=90, help="secondes d'attente des dossiers de suivi")
    p.add_argument("--temoins", action="store_true",
                   help="ajouter les 6 témoins du rapprochement (S31) et vérifier leurs écarts et leur score (S34)")
    p.add_argument("--cacert", help="autorité de test de la plateforme locale (défaut : $DOP_CA, sinon "
                                    "infra/tls/ca.crt copié par scripts/tls-ca.sh)")
    p.add_argument("--autoriser-hote-distant", action="store_true",
                   help="charger une plateforme qui n'est pas locale (recette ; jamais la production)")
    args = p.parse_args(argv)
    args.etat = etat
    if not 1 <= args.assujettis <= 2000:
        p.error("--assujettis : de 1 à 2000")
    if not 0 < args.debit <= 10:
        p.error("--debit : plus de 0 et 10 au plus (au-delà, la gateway répond 429)")
    if urllib.parse.urlparse(args.api).scheme not in ("http", "https"):
        p.error("--api : une adresse http:// ou https://")
    if not hote_local(args.api) and not args.autoriser_hote_distant:
        p.error(f"{args.api} n'est pas une plateforme locale : ajoutez --autoriser-hote-distant (jamais la production)")
    if args.cacert is None and urllib.parse.urlparse(args.api).scheme == "https" and hote_local(args.api):
        args.cacert = os.environ.get("DOP_CA") or str(AUTORITE_PAR_DEFAUT)
        if not Path(args.cacert).is_file():
            p.error(f"autorité de test introuvable ({args.cacert}) : lancez scripts/tls-ca.sh sur la plateforme "
                    "démarrée, ou donnez --cacert (voir docs/tls.md)")
    args.env = lire_env(args.env_file)
    if not args.env.get("DOP_ADMIN_EMAIL") or not args.env.get("DOP_ADMIN_PASSWORD"):
        p.error("DOP_ADMIN_EMAIL et DOP_ADMIN_PASSWORD manquants (environnement ou --env-file .env)")
    return args


def main(argv: list[str] | None = None) -> int:
    args = arguments(argv)
    debut = time.monotonic()
    rng = random.Random(args.graine)
    aujourdhui = date.today()
    api = Api(args.api, args.debit, ssl.create_default_context(cafile=args.cacert) if args.cacert else None)
    comptes = Comptes(api)

    # 1. Administrateur : même fichier de secret TOTP que scripts/smoke-test.sh (enrôlement à la 1re connexion).
    admin = Compte(args.env["DOP_ADMIN_EMAIL"].strip(), "ADMIN", args.env["DOP_ADMIN_PASSWORD"])
    fichier_totp = args.etat / "dop-smoke" / f"{admin.email}.totp"
    admin.secret_totp = args.env.get("DOP_ADMIN_TOTP_SECRET") or (
        fichier_totp.read_text(encoding="utf-8").strip() if fichier_totp.is_file() else None)
    comptes.connecter(admin, fichier_totp)
    print(f"OK   - administrateur connecté ({admin.email})")

    # 2. Comptes de démonstration : autorité de tutelle, un magistrat par ressort (MFA activé, S64).
    agents = generer_agents(rng, args.assujettis, args.graine, aujourdhui)
    if args.temoins:
        agents += generer_temoins(aujourdhui)
    tutelle = comptes.compte_demo(admin, f"tutelle@{DOMAINE}", "AUTORITE_TUTELLE")
    magistrats = {r: comptes.compte_demo(admin, f"magistrat.{sans_accents(r)}@{DOMAINE}", "MAGISTRAT", r)
                  for r in sorted({a.ressort for a in agents})}
    print(f"OK   - comptes de démonstration : 1 autorité de tutelle, {len(magistrats)} magistrat(s)")

    # 3. Liste des assujettis importée puis validée (S11, S70).
    _, liste = api.appel("POST", "/assujettis/import", jeton=comptes.jeton(tutelle),
                         multipart=("file", f"assujettis-demo-{args.graine}.csv", csv_liste(agents)))
    if liste["statut"] != "VALIDEE":
        _, liste = api.appel("POST", f"/assujettis/imports/{liste['importId']}/validation",
                             jeton=comptes.jeton(tutelle))
    print(f"OK   - liste {liste['importId']} validée : {liste['crees']} agent(s) créé(s), "
          f"{liste['misAJour']} mis à jour")

    # 4. Déclarants : compte, déclaration initiale en brouillon ou déposée.
    mdp_declarants = mot_de_passe()
    for agent in agents:
        if agent.scenario != "sans-compte":
            declarer(api, comptes, rng, agent, mdp_declarants, admin, aujourdhui)
    print(f"OK   - {sum(1 for a in agents if a.compte)} déclarant(s), "
          f"{sum(1 for a in agents if a.declaration_id)} déclaration(s) initiale(s), "
          f"dont {sum(1 for a in agents if a.numero_depot)} déposée(s)")

    # 5. Dossiers de suivi (ouverts via RabbitMQ) traités par les magistrats.
    traiter_dossiers(api, comptes, rng, magistrats, agents, args.attente_dossiers)
    statuts = Counter(a.dossier for a in agents if a.dossier)
    print("OK   - dossiers de suivi : " + (", ".join(f"{n} {s}" for s, n in sorted(statuts.items())) or "aucun"))

    # 6. Témoins : rapprochement avec les administrations (S31), écarts conformes aux connecteurs simulés.
    temoins = [a for a in agents if a.temoin]
    if temoins:
        ecarts, scores = verifier_rapprochements(api, comptes, magistrats, temoins, args.attente_dossiers)
        print(f"OK   - rapprochement des {len(temoins)} témoins : {ecarts} écart(s), "
              "conformes aux connecteurs simulés (S31)")
        print(f"OK   - scores de risque des témoins de {min(scores.values())} à {max(scores.values())} sur 100, "
              "le plus élevé pour 3 écarts, le plus faible sans écart (S34) : "
              + ", ".join(f"{cin} {s}" for cin, s in sorted(scores.items())))

    ecrire_comptes(args.sortie, args.api, args.graine, [tutelle, *magistrats.values()], mdp_declarants, agents)
    print(f"OK   - comptes de démonstration écrits dans {args.sortie} (lisible par vous seul)")
    print(f"Fin  - {api.requetes} requêtes en {time.monotonic() - debut:.0f} s")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except ErreurApi as erreur:
        print(f"ERREUR - {erreur}", file=sys.stderr)
        sys.exit(1)
