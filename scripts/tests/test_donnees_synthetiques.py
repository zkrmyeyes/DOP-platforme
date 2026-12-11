"""Tests de scripts/donnees-synthetiques.py (S63), bibliothèque standard seulement.

    python3 -m unittest discover -s scripts/tests -v

Les fonctions pures sont testées directement. Le chargement complet tourne contre une fausse plateforme en mémoire
(serveur HTTP local, ou HTTPS TLS 1.3 avec les certificats de tls-init, S57) qui applique les règles des vrais
services utiles ici : mot de passe provisoire (S48), MFA
obligatoire des magistrats et administrateurs avec refus du rejeu (S64), liste validée avant tout dépôt (S70),
complétude et version de la déclaration (S17, S19), transitions des dossiers (S26 à S30), rapprochement avec les
données simulées des administrations (S31, règles de Comparateur simplifiées). Une horloge factice remplace le temps
du script : les attentes (pas TOTP, débit, dossiers, rapprochements) ne ralentissent pas les tests.
"""
from __future__ import annotations

import base64
import contextlib
import importlib.util
import io
import itertools
import json
import os
import random
import re
import secrets
import shutil
import ssl
import stat
import subprocess
import sys
import tempfile
import threading
import time
import unicodedata
import unittest
from datetime import date, timedelta
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from unittest import mock

CHEMIN = Path(__file__).resolve().parents[1] / "donnees-synthetiques.py"
CERTIFICATS = Path(__file__).resolve().parents[2] / "infra" / "tls" / "generer-certificats.sh"   # tls-init (S57)
_spec = importlib.util.spec_from_file_location("donnees_synthetiques", CHEMIN)
ds = importlib.util.module_from_spec(_spec)
sys.modules["donnees_synthetiques"] = ds      # requis par dataclasses avant l'exécution du module
_spec.loader.exec_module(ds)

ADMIN_EMAIL, ADMIN_MDP = "admin@dop.local", "Admin-Test-2026!"
COLONNES = "cin;nom;prenom;email;fonction;organisme;date_entree_fonction;categorie;ressort"
CIN = re.compile(r"^[A-Za-z]{1,2}\d{5,6}$")        # AssujettiRequest (assujettis-service)
# S31 : données des connecteurs simulés de reconciliation-service (DGI, ANCFCC, NARSA)
SIMULATIONS = Path(__file__).resolve().parents[2] / "reconciliation-service" / "src" / "main" / "resources" / "simulations"


def mots(texte: str) -> set[str]:
    return set(re.findall(r"[a-z0-9]+", unicodedata.normalize("NFKD", texte).encode("ascii", "ignore").decode().lower()))


def ecarts_simules(cin: str, nom: str, prenom: str, sections: dict, annee_revenus: int) -> int:
    """Nombre d'écarts selon les règles de Comparateur (reconciliation-service), simplifiées : fiches de l'agent par
    CIN, ou par nom pour une fiche sans CIN ; titre foncier couvert par un bien dont l'adresse contient la commune et
    dont la superficie est à 10 % près ; véhicule couvert par un véhicule déclaré qui cite son immatriculation, ou sa
    marque et son modèle ; revenus DGI de l'année supérieurs aux revenus déclarés de plus de 10 % et de 10 000 DH."""
    def fiches(fichier):
        return [f for f in json.loads((SIMULATIONS / fichier).read_text(encoding="utf-8"))
                if f["cin"] == cin or (f.get("cin", 0) is None and mots(f["nom"]) == mots(nom)
                                       and mots(f["prenom"]) == mots(prenom))]

    def non_couvertes(titres_ou_vehicules, biens, couvre):
        restants, n = list(biens), 0
        for fiche in titres_ou_vehicules:
            bien = next((b for b in restants if couvre(b, fiche)), None)
            if bien is None:
                n += 1
            else:
                restants.remove(bien)
        return n

    n = non_couvertes(fiches("ancfcc.json"), sections["biens-immobiliers"],
                      lambda b, t: mots(t["commune"]) <= mots(b["adresse"])
                      and abs(b["superficie"] - t["superficie"]) <= t["superficie"] / 10)
    n += non_couvertes(fiches("narsa.json"), [b for b in sections["biens-mobiliers"] if b["categorie"] == "VEHICULE"],
                       lambda b, v: v["immatriculation"].lower() in b["designation"].lower()
                       or mots(v["marque"]) | mots(v["modele"]) <= mots(b["designation"]))
    fisc = next((r for r in fiches("dgi.json") if r["annee"] == annee_revenus), None)
    if fisc:
        declares = sum(r["montantAnnuel"] for r in sections["revenus"])
        n += fisc["revenusImposables"] - declares > max(fisc["revenusImposables"] / 10, 10_000)
    return n


def score_simule(ecarts: int) -> int:
    """S34 : score de risque de la fausse plateforme, qui croît avec les écarts (le vrai vient de scoring-service)."""
    return min(100, 5 + 30 * ecarts)


class Horloge:
    """Temps du script : time.time() et monotonic() avancent aussi de la durée des sleep(), sans attendre."""

    def __init__(self):
        self.decalage = 0.0

    def time(self):
        return time.time() + self.decalage

    def monotonic(self):
        return time.monotonic() + self.decalage

    def sleep(self, secondes):
        self.decalage += max(0.0, secondes)


class Refus(Exception):
    def __init__(self, statut, corps=None, entetes=None):
        super().__init__(statut)
        self.statut, self.corps, self.entetes = statut, corps or {"error": "refus"}, entetes or {}


class Plateforme:
    score = staticmethod(score_simule)      # S34 : remplaçable par un test
    """Fausse plateforme DOP : comptes, liste des assujettis, déclarations et dossiers, en mémoire."""

    def __init__(self, horloge):
        self.horloge = horloge
        self.verrou = threading.Lock()
        self.ids = itertools.count(1)
        self.comptes = {}           # e-mail -> compte
        self.jetons = {}            # jeton d'accès -> e-mail
        self.intermediaires = {}    # jeton intermédiaire -> (e-mail, usage)
        self.listes = {}
        self.assujettis = {}        # CIN -> agent
        self.declarations = {}
        self.dossiers = {}
        self.refus_429_import = 1   # le rate limiting de la gateway refuse le 1er import (429 sans Retry-After)
        self.appels = []
        self.creer_compte(ADMIN_EMAIL, "ADMIN", ADMIN_MDP)

    # ---------- comptes
    def creer_compte(self, email, role, mdp, ressort=None, provisoire=False):
        c = {"id": next(self.ids), "email": email, "role": role, "ressort": ressort, "mdp": mdp,
             "provisoire": provisoire, "actif": True, "secret": None, "attente": None, "dernier_pas": -1}
        self.comptes[email] = c
        return c

    def vue(self, c):
        return {"id": c["id"], "email": c["email"], "role": c["role"], "ressort": c["ressort"], "actif": c["actif"],
                "motDePasseProvisoire": c["provisoire"], "mfaActif": c["secret"] is not None}

    def jeton(self, email):
        j = secrets.token_hex(8)
        self.jetons[j] = email
        return {"accessToken": j, "tokenType": "Bearer", "expiresIn": 900}

    def intermediaire(self, email, usage, **drapeau):
        j = secrets.token_hex(8)
        self.intermediaires[j] = (email, usage)
        return {"mfaToken": j, "expiresIn": 300, **drapeau}

    def etape_suivante(self, c):
        if c["secret"]:
            return self.intermediaire(c["email"], "mfa", mfaRequired=True)
        if c["role"] in ("ADMIN", "MAGISTRAT"):
            return self.intermediaire(c["email"], "enrolement", mfaSetupRequired=True)
        return self.jeton(c["email"])

    def code_valide(self, c, secret, code):
        pas = int(self.horloge.time() // 30)
        for p in (pas - 1, pas, pas + 1):
            if p > c["dernier_pas"] and ds.code_totp(secret, p * 30) == code:
                c["dernier_pas"] = p
                return True
        return False

    def porteur(self, entetes, *roles):
        email = self.jetons.get((entetes.get("Authorization") or "").removeprefix("Bearer "))
        if email is None:
            raise Refus(401)
        c = self.comptes[email]
        if roles and c["role"] not in roles:
            raise Refus(403)
        return c

    def intermediaire_de(self, corps, usage):
        email, u = self.intermediaires.get(corps.get("mfaToken"), (None, None))
        if u != usage:
            raise Refus(401)
        return self.comptes[email]

    # ---------- routage
    def traiter(self, methode, chemin, entetes, brut):
        with self.verrou:
            self.appels.append((methode, chemin))
            corps = json.loads(brut) if brut and entetes.get("Content-Type") == "application/json" else {}
            route, _, requete = chemin.partition("?")
            for motif, action in self.routes():
                m = re.fullmatch(motif, f"{methode} {route}")
                if m:
                    return action(*m.groups(), corps=corps, entetes=entetes, brut=brut, requete=requete)
            raise Refus(404)

    def routes(self):
        return [
            (r"POST /auth/login", self.login), (r"POST /auth/register", self.register),
            (r"POST /auth/mot-de-passe/initial", self.mot_de_passe_initial),
            (r"POST /auth/mfa/enrolement", self.enrolement), (r"POST /auth/mfa/enrolement/activation", self.activation),
            (r"POST /auth/mfa/verify", self.verify),
            (r"GET /auth/users", self.utilisateurs), (r"POST /auth/users", self.creation),
            (r"PUT /auth/users/(\d+)/mot-de-passe", self.reinitialisation),
            (r"DELETE /auth/users/(\d+)/mfa", self.retrait_mfa), (r"PUT /auth/users/(\d+)/statut", self.statut_compte),
            (r"POST /assujettis/import", self.import_csv), (r"POST /assujettis/imports/(\d+)/validation", self.validation),
            (r"GET /declarations", self.mes_declarations), (r"POST /declarations", self.nouvelle_declaration),
            (r"GET /declarations/(\d+)", self.declaration), (r"PATCH /declarations/(\d+)/brouillon", self.brouillon),
            (r"GET /declarations/(\d+)/revenus", self.revenus),
            (r"POST /declarations/(\d+)/(revenus|biens-immobiliers|biens-mobiliers|beneficiaires)", self.section),
            (r"POST /declarations/(\d+)/soumission", self.soumission),
            (r"GET /workflow/dossiers", self.liste_dossiers),
            (r"POST /workflow/dossiers/(\d+)/(examen|observations|cloture)", self.action_dossier),
            (r"GET /workflow/dossiers/(\d+)/rapprochement", self.rapprochement),
            (r"POST /workflow/mes-dossiers/(\d+)/observations/(\d+)/reponse", self.reponse),
        ]

    # ---------- auth-service
    def login(self, corps, **_):
        c = self.comptes.get(corps["email"])
        if c is None or not c["actif"] or c["mdp"] != corps["password"]:
            raise Refus(401)
        if c["provisoire"]:
            return 200, self.intermediaire(c["email"], "mot-de-passe", passwordChangeRequired=True)
        return 200, self.etape_suivante(c)

    def register(self, corps, **_):
        if corps["email"] in self.comptes:
            raise Refus(409)
        return 201, self.vue(self.creer_compte(corps["email"], "DECLARANT", corps["password"]))

    def mot_de_passe_initial(self, corps, **_):
        c = self.intermediaire_de(corps, "mot-de-passe")
        if len(corps["nouveauMotDePasse"]) < 8:
            raise Refus(400)
        c["mdp"], c["provisoire"] = corps["nouveauMotDePasse"], False
        return 200, self.etape_suivante(c)

    def enrolement(self, corps, **_):
        c = self.intermediaire_de(corps, "enrolement")
        c["attente"] = base64.b32encode(secrets.token_bytes(20)).decode().rstrip("=")
        return 200, {"secret": c["attente"], "otpauthUri": "otpauth://totp/DOP"}

    def activation(self, corps, **_):
        c = self.intermediaire_de(corps, "enrolement")
        if not self.code_valide(c, c["attente"], corps["code"]):
            raise Refus(401)
        c["secret"] = c["attente"]
        return 200, self.jeton(c["email"])

    def verify(self, corps, **_):
        c = self.intermediaire_de(corps, "mfa")
        if not self.code_valide(c, c["secret"], corps["code"]):
            raise Refus(401, {"error": "Code MFA invalide"})
        return 200, self.jeton(c["email"])

    def utilisateurs(self, entetes, **_):
        self.porteur(entetes, "ADMIN")
        return 200, [self.vue(c) for c in self.comptes.values()]

    def creation(self, corps, entetes, **_):
        self.porteur(entetes, "ADMIN")
        if (corps["role"] == "MAGISTRAT") != (corps.get("ressort") is not None):
            raise Refus(400)
        if corps["email"] in self.comptes:
            raise Refus(409)
        provisoire = secrets.token_urlsafe(9)
        c = self.creer_compte(corps["email"], corps["role"], provisoire, corps.get("ressort"), provisoire=True)
        return 201, {"utilisateur": self.vue(c), "motDePasseProvisoire": provisoire}

    def compte_vise(self, id_, entetes):
        admin = self.porteur(entetes, "ADMIN")
        c = next(c for c in self.comptes.values() if c["id"] == int(id_))
        if c is admin:
            raise Refus(409)
        return c

    def reinitialisation(self, id_, entetes, **_):
        c = self.compte_vise(id_, entetes)
        c["mdp"], c["provisoire"] = secrets.token_urlsafe(9), True
        return 200, {"utilisateur": self.vue(c), "motDePasseProvisoire": c["mdp"]}

    def retrait_mfa(self, id_, entetes, **_):
        c = self.compte_vise(id_, entetes)
        c["secret"], c["dernier_pas"] = None, -1
        return 204, None

    def statut_compte(self, id_, corps, entetes, **_):
        c = self.compte_vise(id_, entetes)
        c["actif"] = corps["actif"]
        return 200, self.vue(c)

    # ---------- assujettis-service
    def import_csv(self, entetes, brut, **_):
        self.porteur(entetes, "AUTORITE_TUTELLE")
        if self.refus_429_import:
            self.refus_429_import -= 1
            raise Refus(429)
        frontiere = entetes["Content-Type"].split("boundary=")[1]
        partie = brut.split(f"--{frontiere}".encode())[1]
        assert b'name="file"; filename="' in partie and b'.csv"' in partie, partie[:200]
        texte = partie.split(b"\r\n\r\n", 1)[1].rsplit(b"\r\n", 1)[0].decode("utf-8")
        assert texte.startswith("﻿"), "marque UTF-8 attendue"
        lignes = texte[1:].splitlines()
        assert lignes[0] == COLONNES, lignes[0]
        liste = {"importId": next(self.ids), "statut": "BROUILLON", "crees": 0, "misAJour": 0}
        for ligne in lignes[1:]:
            cin, nom, prenom, email, fonction, organisme, entree, categorie, ressort = ligne.split(";")
            assert CIN.match(cin) and "@" in email and re.fullmatch(r"\d\d/\d\d/\d{4}", entree), ligne
            liste["misAJour" if cin in self.assujettis else "crees"] += 1
            self.assujettis[cin] = {"email": email, "ressort": ressort, "categorie": categorie,
                                    "liste": liste["importId"], "cin": cin, "nom": nom, "prenom": prenom}
        self.listes[liste["importId"]] = liste
        return 201, liste

    def validation(self, id_, entetes, **_):
        self.porteur(entetes, "AUTORITE_TUTELLE")
        self.listes[int(id_)]["statut"] = "VALIDEE"
        return 200, self.listes[int(id_)]

    # ---------- declaration-service
    def a_moi(self, id_, entetes):
        c = self.porteur(entetes, "DECLARANT")
        d = self.declarations.get(int(id_))
        if d is None or d["declarant"] != c["email"]:
            raise Refus(404)
        return d

    @staticmethod
    def publique(d):
        return {k: v for k, v in d.items() if k not in ("declarant", "sections")}

    def mes_declarations(self, entetes, **_):
        c = self.porteur(entetes, "DECLARANT")
        return 200, [self.publique(d) for d in self.declarations.values() if d["declarant"] == c["email"]]

    def nouvelle_declaration(self, corps, entetes, **_):
        c = self.porteur(entetes, "DECLARANT")
        d = {"id": next(self.ids), "type": corps["type"], "statut": "BROUILLON", "anneeReference": None,
             "observations": None, "version": 0, "numeroDepot": None, "declarant": c["email"],
             "sections": {"revenus": [], "biens-immobiliers": [], "biens-mobiliers": [], "beneficiaires": []}}
        self.declarations[d["id"]] = d
        return 201, self.publique(d)

    def declaration(self, id_, entetes, **_):
        return 200, self.publique(self.a_moi(id_, entetes))

    def modifiable(self, id_, entetes, version=None):
        d = self.a_moi(id_, entetes)
        if d["statut"] != "BROUILLON":
            raise Refus(409)
        if version is not None and version != d["version"]:
            raise Refus(409, {"error": "version"})
        return d

    def brouillon(self, id_, corps, entetes, **_):
        d = self.modifiable(id_, entetes, corps.get("version"))
        assert 2000 <= corps["anneeReference"] <= 2100
        d.update(anneeReference=corps["anneeReference"], observations=corps.get("observations"))
        d["version"] += 1
        return 200, self.publique(d)

    def revenus(self, id_, entetes, **_):
        # Même forme que RevenusResponse : l'année (celle de la déclaration - 1), le détail et le total
        liste = self.a_moi(id_, entetes)["sections"]["revenus"]
        return 200, {"annee": date.today().year - 1, "revenus": liste,
                     "total": sum(r["montantAnnuel"] for r in liste)}

    def section(self, id_, nom, corps, entetes, **_):
        d = self.modifiable(id_, entetes)
        if nom == "beneficiaires":
            naissance = date.fromisoformat(corps["dateNaissance"])
            assert naissance < date.today()
            if corps["lienParente"] == "ENFANT_MINEUR":
                assert naissance > date.today() - timedelta(days=18 * 365), corps
        else:
            montant = corps.get("montantAnnuel") or corps.get("valeurEstimee") or corps.get("valeur")
            assert montant > 0, corps
        element = {"id": next(self.ids), **corps}
        d["sections"][nom].append(element)
        d["version"] += 1           # chaque section modifie la déclaration (verrou optimiste)
        return 201, element

    def soumission(self, id_, corps, entetes, **_):
        d = self.modifiable(id_, entetes, corps.get("version"))
        if corps.get("attestationSurLHonneur") is not True:
            raise Refus(400, {"error": "attestation sur l'honneur requise"})
        manquants = [c for c, vide in (("anneeReference", d["anneeReference"] is None),
                                       ("revenus", not d["sections"]["revenus"])) if vide]
        if manquants:     # comme SoumissionService : 422 avec la liste des éléments manquants
            raise Refus(422, {"error": "Déclaration incomplète", "details": [{"champ": c} for c in manquants]})
        agent = next((a for a in self.assujettis.values() if a["email"] == d["declarant"]), None)
        if agent is None or self.listes[agent["liste"]]["statut"] != "VALIDEE":
            raise Refus(409, {"error": "hors liste validée"})
        d.update(statut="SOUMISE", numeroDepot=f"DOP-2026-{d['id']:06d}")
        dossier = {"id": next(self.ids), "declarationId": d["id"], "numeroDepot": d["numeroDepot"],
                   "ressort": agent["ressort"], "statut": "OUVERT", "declarantEmail": d["declarant"],
                   "observations": [], "visible": self.horloge.time() + 3,     # ouvert via RabbitMQ, 3 s après
                   # S31 : rapproché par reconciliation-service (RabbitMQ, appels internes), 8 s après le dépôt
                   "rapproche": self.horloge.time() + 8,
                   "ecarts": ecarts_simules(agent["cin"], agent["nom"], agent["prenom"], d["sections"],
                                            date.today().year - 1)}
        self.dossiers[dossier["id"]] = dossier
        return 200, self.publique(d)

    # ---------- workflow-service
    def liste_dossiers(self, entetes, requete, **_):
        juge = self.porteur(entetes, "MAGISTRAT")
        params = dict(p.split("=") for p in requete.split("&"))
        page, taille = int(params["page"]), int(params["taille"])
        assert 1 <= taille <= 100
        siens = [self.resume(d) for d in self.dossiers.values()
                 if d["ressort"] == juge["ressort"] and d["visible"] <= self.horloge.time()]
        return 200, {"dossiers": siens[page * taille:(page + 1) * taille], "page": page, "taille": taille,
                     "total": len(siens)}

    @staticmethod
    def resume(d):
        return {k: d[k] for k in ("id", "declarationId", "numeroDepot", "ressort", "statut")}

    def action_dossier(self, id_, action, corps, entetes, **_):
        juge = self.porteur(entetes, "MAGISTRAT")
        d = self.dossiers[int(id_)]
        if d["ressort"] != juge["ressort"]:
            raise Refus(403)
        permis = {"examen": ("OUVERT",), "observations": ("EN_EXAMEN", "REPONSE_RECUE"),
                  "cloture": ("EN_EXAMEN", "REPONSE_RECUE")}[action]
        if d["statut"] not in permis:
            raise Refus(409, {"error": f"transition interdite depuis {d['statut']}"})
        if action == "observations":
            assert len(corps["texte"]) >= 3
            d["observations"].append({"id": next(self.ids), "texte": corps["texte"], "reponse": None})
        elif action == "cloture":
            assert len(corps["motif"]) >= 3
        d["statut"] = {"examen": "EN_EXAMEN", "observations": "OBSERVATION_EMISE", "cloture": "CLOTURE"}[action]
        return 200, {**self.resume(d), "observations": d["observations"]}

    def rapprochement(self, id_, entetes, **_):
        juge = self.porteur(entetes, "MAGISTRAT")
        d = self.dossiers.get(int(id_))
        if d is None or d["ressort"] != juge["ressort"] or d["visible"] > self.horloge.time():
            raise Refus(404)
        if d["rapproche"] > self.horloge.time():
            return 200, {"effectue": False, "sources": [], "nombreEcarts": 0, "aExaminer": 0, "ecarts": [],
                         "risque": None}
        score = self.score(d["ecarts"])
        risque = None if score is None else {"score": score, "niveau": "ELEVE" if score >= 70 else
                                             "MOYEN" if score >= 40 else "FAIBLE", "facteurs": [],
                                             "modele": "dop-risque-1"}
        return 200, {"effectue": True, "sources": [{"code": c} for c in ("DGI", "ANCFCC", "NARSA")],
                     "nombreEcarts": d["ecarts"], "aExaminer": d["ecarts"], "ecarts": [], "risque": risque}

    def reponse(self, id_, observation_id, corps, entetes, **_):
        c = self.porteur(entetes, "DECLARANT")
        d = self.dossiers[int(id_)]
        if d["declarantEmail"] != c["email"] or d["statut"] != "OBSERVATION_EMISE":
            raise Refus(403)
        observation = next(o for o in d["observations"] if o["id"] == int(observation_id))
        observation["reponse"] = corps["texte"]
        d["statut"] = "REPONSE_RECUE"
        return 200, {"id": d["id"], "statut": d["statut"]}


def serveur(plateforme, tls=None):
    class Gestionnaire(BaseHTTPRequestHandler):
        def log_message(self, *args):
            pass

        def traiter(self):
            brut = self.rfile.read(int(self.headers.get("Content-Length") or 0))
            try:
                statut, corps, entetes = *plateforme.traiter(self.command, self.path, self.headers, brut), {}
            except Refus as refus:
                statut, corps, entetes = refus.statut, refus.corps, refus.entetes
            donnees = b"" if corps is None else json.dumps(corps).encode()
            self.send_response(statut)
            for nom, valeur in entetes.items():
                self.send_header(nom, valeur)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(donnees)))
            self.end_headers()
            self.wfile.write(donnees)

        do_GET = do_POST = do_PUT = do_PATCH = do_DELETE = traiter

    httpd = ThreadingHTTPServer(("127.0.0.1", 0), Gestionnaire)
    if tls:     # S57 : HTTPS, TLS 1.3 seulement, comme la gateway ; tls = (certificat, clé)
        contexte = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        contexte.minimum_version = ssl.TLSVersion.TLSv1_3
        contexte.load_cert_chain(*tls)
        httpd.socket = contexte.wrap_socket(httpd.socket, server_side=True)
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    return httpd


def generer_certificats(dossier: Path) -> Path:
    """Certificats de test comme les crée tls-init ; renvoie le dossier."""
    dossier.mkdir(parents=True)
    subprocess.run(["sh", str(CERTIFICATS), str(dossier)], capture_output=True, check=True)
    return dossier


class FonctionsPures(unittest.TestCase):
    def test_totp_conforme_au_rfc_6238(self):
        rfc = base64.b32encode(b"12345678901234567890").decode()      # vecteurs de l'annexe B (SHA-1)
        for instant, attendu in [(59, "287082"), (1111111109, "081804"), (1111111111, "050471"),
                                 (1234567890, "005924"), (2000000000, "279037"), (20000000000, "353130")]:
            self.assertEqual(ds.code_totp(rfc, instant), attendu)
        self.assertEqual(ds.code_totp(rfc.lower().rstrip("="), 59), "287082")    # casse et bourrage tolérés

    def test_meme_graine_memes_personnes_toutes_fictives(self):
        aujourdhui = date(2026, 12, 10)
        agents = ds.generer_agents(random.Random(7), 500, 7, aujourdhui)
        self.assertEqual(agents, ds.generer_agents(random.Random(7), 500, 7, aujourdhui))
        self.assertNotEqual([a.email for a in agents], [a.email for a in ds.generer_agents(random.Random(8), 500, 8,
                                                                                            aujourdhui)])
        self.assertEqual(len({a.cin for a in agents}), 500)
        self.assertEqual(len({a.email for a in agents}), 500)
        for a in agents:
            self.assertRegex(a.cin, CIN)
            self.assertTrue(a.cin.startswith("ZZ07"))
            self.assertRegex(a.email, r"^[a-z-]+\.[a-z-]+\.07\d{4}@dop-demo\.test$")
            self.assertTrue(aujourdhui - timedelta(days=900) <= a.entree <= aujourdhui - timedelta(days=20))
            self.assertIn(a.categorie, ds.CATEGORIES)
            self.assertIn(a.ressort, ds.RESSORTS)
        self.assertEqual({a.scenario for a in agents}, {s for s, _ in ds.SCENARIOS})
        self.assertEqual({a.ressort for a in agents}, set(ds.RESSORTS))

    def test_temoins_du_rapprochement_hors_des_cin_tires(self):
        temoins = ds.generer_temoins(date(2026, 12, 10))
        tires = {a.cin for g in (0, 7, 63, 99, 2026) for a in ds.generer_agents(random.Random(g), 2000, g,
                                                                                 date(2026, 12, 10))}
        self.assertEqual([a.cin for a in temoins], [f"ZZ9000{i}" for i in range(1, 7)])
        self.assertFalse({a.cin for a in temoins} & tires)       # 5 chiffres après « ZZ », jamais 6
        for a in temoins:
            self.assertRegex(a.cin, CIN)
            self.assertRegex(a.email, r"^[a-z-]+\.[a-z-]+\.temoin@dop-demo\.test$")
            self.assertEqual((a.ressort, a.scenario), ("CRC_RABAT", "depot"))
        self.assertEqual(sum(t["ecarts"] for t in ds.TEMOINS), 7)

    def test_csv_au_format_de_l_import(self):
        agents = ds.generer_agents(random.Random(1), 50, 1, date(2026, 12, 10))
        texte = ds.csv_liste(agents).decode("utf-8")
        self.assertTrue(texte.startswith("﻿"))
        lignes = texte[1:].splitlines()
        self.assertEqual(lignes[0], COLONNES)
        self.assertEqual(len(lignes), 51)
        for ligne, agent in zip(lignes[1:], agents):
            champs = ligne.split(";")
            self.assertEqual(len(champs), 9, ligne)
            self.assertEqual(champs[0], agent.cin)
            self.assertEqual(champs[6], agent.entree.strftime("%d/%m/%Y"))
            for champ in champs:      # injection de formule refusée par le service (TEXTE_SUR)
                self.assertNotIn(champ[:1], "=+-@\t\r", ligne)

    def test_seules_les_plateformes_locales_sont_acceptees_par_defaut(self):
        for url in ["http://localhost:8080", "http://127.0.0.1:8080", "http://[::1]:8080", "https://dop.test",
                    "http://api.dop.localhost"]:
            self.assertTrue(ds.hote_local(url), url)
        for url in ["https://dop.example.com", "http://10.0.0.5:8080", "http://192.168.1.10",
                    "http://localhost.example.com", "http://dop.test.example.com", "file:///etc/passwd"]:
            self.assertFalse(ds.hote_local(url), url)

    def test_lit_seulement_les_variables_de_l_administrateur(self):
        with tempfile.TemporaryDirectory() as dossier:
            env = Path(dossier) / ".env"
            env.write_text("# commentaire\nJWT_SECRET=ne-pas-lire\nDOP_ADMIN_EMAIL=\"admin@dop.local\"\n"
                           "DOP_ADMIN_PASSWORD='fichier'\nDOP_ADMIN_TOTP_SECRET=\n", encoding="utf-8")
            with mock.patch.dict(os.environ, {"DOP_ADMIN_PASSWORD": "environnement", "DOP_ADMIN_TOTP_SECRET": ""}):
                valeurs = ds.lire_env(str(env))
        self.assertEqual(valeurs, {"DOP_ADMIN_EMAIL": "admin@dop.local", "DOP_ADMIN_PASSWORD": "environnement",
                                   "DOP_ADMIN_TOTP_SECRET": ""})

    def test_arguments_refuses(self):
        env = {"DOP_ADMIN_EMAIL": ADMIN_EMAIL, "DOP_ADMIN_PASSWORD": ADMIN_MDP}
        cas = [["--api", "https://dop.example.com"], ["--api", "file:///etc/passwd", "--autoriser-hote-distant"],
               ["--assujettis", "0"], ["--assujettis", "2001"], ["--debit", "0"], ["--debit", "11"]]
        with mock.patch.dict(os.environ, env), contextlib.redirect_stderr(io.StringIO()):
            for argv in cas:
                with self.assertRaises(SystemExit, msg=argv) as fin:
                    ds.arguments(argv)
                self.assertEqual(fin.exception.code, 2)
            self.assertTrue(ds.arguments(["--api", "https://recette.example.com", "--autoriser-hote-distant"]))
        with mock.patch.dict(os.environ, {"DOP_ADMIN_EMAIL": "", "DOP_ADMIN_PASSWORD": ""}), \
                contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
            ds.arguments([])


    def test_https_local_avec_l_autorite_de_test(self):
        env = {"DOP_ADMIN_EMAIL": ADMIN_EMAIL, "DOP_ADMIN_PASSWORD": ADMIN_MDP, "DOP_CA": ""}
        with tempfile.TemporaryDirectory() as dossier, mock.patch.dict(os.environ, env), \
                mock.patch.object(ds, "AUTORITE_PAR_DEFAUT", Path(dossier) / "absente.crt"):
            erreur = io.StringIO()
            with contextlib.redirect_stderr(erreur), self.assertRaises(SystemExit) as fin:
                ds.arguments([])                                   # https://localhost:8443 par défaut
            self.assertEqual(fin.exception.code, 2)
            self.assertIn("scripts/tls-ca.sh", erreur.getvalue())
            autorite = Path(dossier) / "ca.crt"
            autorite.write_text("autorité de test", encoding="utf-8")
            with mock.patch.dict(os.environ, {"DOP_CA": str(autorite)}):
                self.assertEqual(ds.arguments([]).cacert, str(autorite))
            with mock.patch.object(ds, "AUTORITE_PAR_DEFAUT", autorite):
                self.assertEqual(ds.arguments([]).cacert, str(autorite))
            self.assertIsNone(ds.arguments(["--api", "http://localhost:8080"]).cacert)    # HTTP : sans objet
            self.assertIsNone(ds.arguments(["--api", "https://recette.example.com",          # autorité publique
                                            "--autoriser-hote-distant"]).cacert)


class ClientApi(unittest.TestCase):
    def setUp(self):
        self.horloge = Horloge()
        self.plateforme = Plateforme(self.horloge)
        self.httpd = serveur(self.plateforme)
        self.url = f"http://127.0.0.1:{self.httpd.server_port}"
        patch = mock.patch.object(ds, "time", self.horloge)
        patch.start()
        self.addCleanup(patch.stop)

    def tearDown(self):
        self.httpd.shutdown()
        self.httpd.server_close()

    def test_reessaie_le_rate_limiting_mais_pas_un_verrouillage(self):
        api = ds.Api(self.url, 10)
        reponses = iter([Refus(429), Refus(503), (200, {"ok": True})])

        def suivante(*_, **__):
            r = next(reponses)
            if isinstance(r, Refus):
                raise r
            return r
        with mock.patch.object(self.plateforme, "login", suivante):
            self.assertEqual(api.appel("POST", "/auth/login", {}), (200, {"ok": True}))
        self.assertEqual(api.requetes, 3)

        verrou = Refus(429, {"error": "Trop de tentatives"}, {"Retry-After": "900"})
        with mock.patch.object(self.plateforme, "login", side_effect=verrou), \
                self.assertRaises(ds.ErreurApi) as erreur:
            api.appel("POST", "/auth/login", {})
        self.assertEqual(erreur.exception.statut, 429)
        self.assertEqual(api.requetes, 4)      # aucun nouvel essai

    def test_un_statut_attendu_n_est_pas_une_erreur(self):
        api = ds.Api(self.url, 10)
        self.plateforme.creer_compte("deja@dop-demo.test", "DECLARANT", "x" * 8)
        statut, _ = api.appel("POST", "/auth/register", {"email": "deja@dop-demo.test", "password": "y" * 8},
                              attendus=(201, 409))
        self.assertEqual(statut, 409)
        with self.assertRaises(ds.ErreurApi) as erreur:
            api.appel("GET", "/declarations")
        self.assertEqual(erreur.exception.statut, 401)

    def test_rejeu_du_code_totp_puis_pas_suivant(self):
        comptes = ds.Comptes(ds.Api(self.url, 10))
        admin = ds.Compte(ADMIN_EMAIL, "ADMIN", ADMIN_MDP)
        with tempfile.TemporaryDirectory() as dossier:
            fichier = Path(dossier) / "etat" / "admin.totp"
            comptes.connecter(admin, fichier)                      # enrôlement à la 1re connexion
            self.assertEqual(fichier.read_text().strip(), self.plateforme.comptes[ADMIN_EMAIL]["secret"])
            self.assertEqual(stat.S_IMODE(fichier.stat().st_mode), 0o600)
        autre_session = ds.Comptes(comptes.api)                    # ignore le code déjà utilisé
        avant = self.horloge.decalage
        autre_session.connecter(admin)
        self.assertGreater(self.horloge.decalage - avant, 0)      # 401 (rejeu), attente du pas suivant
        self.assertEqual([c for _, c in self.plateforme.appels].count("/auth/mfa/verify"), 2)

        faux = base64.b32encode(b"0" * 20).decode()
        admin.secret_totp = faux                                   # mauvais secret : message clair
        with self.assertRaises(SystemExit) as fin:
            ds.Comptes(comptes.api).connecter(admin)
        self.assertIn("refusé deux fois", str(fin.exception))


class Chargement(unittest.TestCase):
    def setUp(self):
        self.horloge = Horloge()
        self.plateforme = Plateforme(self.horloge)
        self.httpd = serveur(self.plateforme)
        self.dossier = tempfile.TemporaryDirectory()
        self.sortie = Path(self.dossier.name) / "demo" / "comptes.md"
        for patch in (mock.patch.object(ds, "time", self.horloge),
                      mock.patch.dict(os.environ, {"DOP_ADMIN_EMAIL": ADMIN_EMAIL, "DOP_ADMIN_PASSWORD": ADMIN_MDP,
                                                   "XDG_STATE_HOME": self.dossier.name})):
            patch.start()
            self.addCleanup(patch.stop)

    def tearDown(self):
        self.httpd.shutdown()
        self.httpd.server_close()
        self.dossier.cleanup()

    def charger(self, *options):
        sortie = io.StringIO()
        argv = ["--api", f"http://127.0.0.1:{self.httpd.server_port}", "--graine", "7", "--debit", "10",
                "--sortie", str(self.sortie), *options]
        with contextlib.redirect_stdout(sortie):
            self.assertEqual(ds.main(argv), 0)
        return sortie.getvalue()

    def test_charge_liste_declarations_et_dossiers_sans_rien_afficher_de_secret(self):
        journal = self.charger("--assujettis", "40")
        p = self.plateforme
        agents = ds.generer_agents(random.Random(7), 40, 7, date.today())
        par_scenario = {s: [a for a in agents if a.scenario == s] for s, _ in ds.SCENARIOS}

        self.assertEqual(len(p.assujettis), 40)
        self.assertEqual([liste["statut"] for liste in p.listes.values()], ["VALIDEE"])
        declarants = {c["email"] for c in p.comptes.values() if c["role"] == "DECLARANT"}
        self.assertEqual(declarants, {a.email for a in agents if a.scenario != "sans-compte"})
        soumises = [d for d in p.declarations.values() if d["statut"] == "SOUMISE"]
        self.assertEqual(len(soumises), len(par_scenario["depot"]))
        self.assertEqual(len(p.declarations), len(par_scenario["depot"]) + len(par_scenario["brouillon"]))
        self.assertTrue(all(d["sections"]["revenus"] and d["anneeReference"] for d in p.declarations.values()))
        self.assertEqual(len(p.dossiers), len(soumises))
        statuts = {d["statut"] for d in p.dossiers.values()}
        self.assertLessEqual(statuts, {"OUVERT", "EN_EXAMEN", "OBSERVATION_EMISE", "REPONSE_RECUE", "CLOTURE"})
        self.assertGreaterEqual(len(statuts), 3)
        magistrats = [c for c in p.comptes.values() if c["role"] == "MAGISTRAT"]
        self.assertEqual({c["ressort"] for c in magistrats}, {a.ressort for a in agents})
        self.assertTrue(all(c["secret"] for c in magistrats))      # MFA activé à la 1re connexion

        fichier = self.sortie.read_text(encoding="utf-8")
        self.assertEqual(stat.S_IMODE(self.sortie.stat().st_mode), 0o600)
        self.assertEqual(stat.S_IMODE(self.sortie.parent.stat().st_mode), 0o700)
        for c in magistrats:
            self.assertIn(f"| MAGISTRAT | {c['email']} | {c['mdp']} | {c['secret']} |", fichier)
        mdp_commun = {c["mdp"] for c in p.comptes.values() if c["role"] == "DECLARANT"}
        self.assertEqual(len(mdp_commun), 1)
        self.assertIn(f"`{mdp_commun.pop()}`", fichier)
        for d in soumises:
            self.assertIn(d["numeroDepot"], fichier)
        secrets_ = [c["mdp"] for c in p.comptes.values()] + [c["secret"] for c in p.comptes.values() if c["secret"]]
        self.assertFalse([s for s in secrets_ if s in journal], journal)
        self.assertIn("dossiers de suivi :", journal)

    def test_une_nouvelle_execution_reprend_sans_doublon(self):
        self.charger("--assujettis", "15")
        p = self.plateforme
        avant = {d["id"]: d["statut"] for d in p.dossiers.values()}
        nb_declarations = len(p.declarations)
        elements = {d["id"]: sum(map(len, d["sections"].values())) for d in p.declarations.values()}
        juge = next(c for c in p.comptes.values() if c["role"] == "MAGISTRAT")
        juge["actif"] = False                                     # désactivé entre-temps : réactivé

        journal = self.charger("--assujettis", "15")
        self.assertIn("0 agent(s) créé(s), 15 mis à jour", journal)
        self.assertEqual(len(p.declarations), nb_declarations)
        self.assertEqual({d["id"]: sum(map(len, d["sections"].values())) for d in p.declarations.values()}, elements)
        self.assertEqual(len(p.dossiers), len(avant))
        for id_, statut in avant.items():                         # déjà traités : inchangés
            if statut != "OUVERT":
                self.assertEqual(p.dossiers[id_]["statut"], statut)
        self.assertTrue(juge["actif"])
        mdp = re.search(r"Mot de passe commun : `([^`]+)`", self.sortie.read_text(encoding="utf-8")).group(1)
        self.assertTrue(all(c["mdp"] == mdp for c in p.comptes.values() if c["role"] == "DECLARANT"))
        self.assertEqual(p.appels.count(("GET", "/auth/users")), 1)     # liste des comptes lue une seule fois

    def test_temoins_du_rapprochement_deposes_puis_verifies(self):
        journal = self.charger("--assujettis", "5", "--temoins")
        p = self.plateforme

        self.assertEqual(len(p.assujettis), 11)
        temoins = {cin: a for cin, a in p.assujettis.items() if cin in {t["cin"] for t in ds.TEMOINS}}
        dossiers = [d for d in p.dossiers.values() if d["declarantEmail"] in {a["email"] for a in temoins.values()}]
        self.assertEqual(len(dossiers), 6)
        self.assertEqual({d["statut"] for d in dossiers}, {"OUVERT"})     # laissés au magistrat (S33)
        self.assertEqual(sorted(d["ecarts"] for d in dossiers), [0, 1, 1, 1, 1, 3])
        self.assertIn("rapprochement des 6 témoins : 7 écart(s), conformes aux connecteurs simulés (S31)", journal)
        self.assertIn("scores de risque des témoins de 5 à 95 sur 100, le plus élevé pour 3 écarts, le plus faible "
                      "sans écart (S34) : ZZ90001 5, ZZ90002 35, ZZ90003 35, ZZ90004 35, ZZ90005 35, ZZ90006 95", journal)
        fichier = self.sortie.read_text(encoding="utf-8")
        self.assertIn("## Témoins du rapprochement (6, ressort CRC_RABAT)", fichier)
        self.assertIn("| hicham.lahlou.temoin@dop-demo.test | ZZ90006 | 3 |", fichier)

        journal = self.charger("--assujettis", "5", "--temoins")      # relance : rien en double, mêmes écarts
        self.assertIn("0 agent(s) créé(s), 11 mis à jour", journal)
        self.assertEqual(len(p.dossiers), len([d for d in p.declarations.values() if d["statut"] == "SOUMISE"]))
        self.assertIn("rapprochement des 6 témoins : 7 écart(s)", journal)

    def test_un_ecart_inattendu_arrete_le_chargement(self):
        temoins = [dict(t) for t in ds.TEMOINS]
        temoins[0]["ecarts"] = 1                                   # Nadia Alaoui est conforme : 0 écart
        with mock.patch.object(ds, "TEMOINS", temoins), self.assertRaises(SystemExit) as fin:
            self.charger("--assujettis", "2", "--temoins")

        self.assertRegex(str(fin.exception.code),
                         r"^rapprochement des témoins \(S31\) : ZZ90001 \(DOP-2026-\d{6}\) : 0 écart\(s\) au lieu de 1$")

    def test_un_score_de_risque_absent_arrete_le_chargement(self):
        # S34 : sans score (scoring-service muet) pour un témoin, le chargement s'arrête en le nommant
        with mock.patch.object(Plateforme, "score", staticmethod(lambda ecarts: None if ecarts == 3 else 10)), \
                self.assertRaises(SystemExit) as fin:
            self.charger("--assujettis", "2", "--temoins")
        self.assertRegex(str(fin.exception.code),
                         r"^score de risque des témoins \(S34\) : absent ou hors de 0 à 100 pour ZZ90006 \(DOP-2026-\d{6}\)$")

    def test_des_scores_de_risque_mal_ordonnes_arretent_le_chargement(self):
        # le témoin aux 3 écarts n'a pas le score le plus élevé
        with mock.patch.object(Plateforme, "score", staticmethod(lambda ecarts: 60 - 10 * ecarts)), \
                self.assertRaises(SystemExit) as fin:
            self.charger("--assujettis", "2", "--temoins")
        self.assertIn("score de risque des témoins (S34) : ZZ90006 (3 écarts) devrait avoir le plus élevé",
                      str(fin.exception.code))

    def test_reconnexion_quand_le_jeton_va_expirer(self):
        # Jetons renouvelés toutes les 0,5 s (au lieu de 10 min) : les comptes à MFA se reconnectent avec un code
        # TOTP, en attendant le pas suivant quand le code courant vient de servir.
        with mock.patch.object(ds, "JETON_DUREE_MAX", 0.5):
            self.charger("--assujettis", "8", "--attente-dossiers", "3600")
        self.assertGreater(self.plateforme.appels.count(("POST", "/auth/mfa/verify")), 0)
        self.assertEqual(len(self.plateforme.dossiers),
                         sum(1 for d in self.plateforme.declarations.values() if d["statut"] == "SOUMISE"))


@unittest.skipUnless(shutil.which("openssl"), "openssl est nécessaire pour générer les certificats de test")
class ChargementHttps(unittest.TestCase):
    """S57 : chargement en HTTPS TLS 1.3, certificat de la gateway vérifié avec l'autorité de test (DOP_CA)."""

    def setUp(self):
        self.horloge = Horloge()
        self.plateforme = Plateforme(self.horloge)
        self.dossier = tempfile.TemporaryDirectory()
        self.addCleanup(self.dossier.cleanup)
        racine = Path(self.dossier.name)
        self.tls = generer_certificats(racine / "tls")
        self.httpd = serveur(self.plateforme, (self.tls / "gateway.crt", self.tls / "gateway.key"))
        self.addCleanup(self.httpd.server_close)
        self.addCleanup(self.httpd.shutdown)
        for patch in (mock.patch.object(ds, "time", self.horloge),
                      mock.patch.dict(os.environ, {"DOP_ADMIN_EMAIL": ADMIN_EMAIL, "DOP_ADMIN_PASSWORD": ADMIN_MDP,
                                                   "XDG_STATE_HOME": str(racine), "DOP_CA": str(self.tls / "ca.crt")})):
            patch.start()
            self.addCleanup(patch.stop)

    def charger(self) -> str:
        sortie = io.StringIO()
        argv = ["--api", f"https://127.0.0.1:{self.httpd.server_port}", "--assujettis", "6", "--graine", "7",
                "--debit", "10", "--sortie", str(Path(self.dossier.name) / "demo" / "comptes.md")]
        with contextlib.redirect_stdout(sortie):
            self.assertEqual(ds.main(argv), 0)
        return sortie.getvalue()

    def test_charge_en_tls13_avec_l_autorite_de_test(self):
        journal = self.charger()

        self.assertEqual(len(self.plateforme.assujettis), 6)
        self.assertIn("6 agent(s) créé(s), 0 mis à jour", journal)

    def test_refuse_une_gateway_dont_l_autorite_n_est_pas_la_bonne(self):
        autre = generer_certificats(Path(self.dossier.name) / "autre")
        with mock.patch.dict(os.environ, {"DOP_CA": str(autre / "ca.crt")}), \
                self.assertRaises(SystemExit) as fin:
            self.charger()

        self.assertIn("certificat de la gateway refusé", str(fin.exception.code))
        self.assertEqual(self.plateforme.appels, [])          # aucune requête n'a abouti, aucun nouvel essai


if __name__ == "__main__":
    unittest.main()
