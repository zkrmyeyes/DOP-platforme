"""S61 - Inscription de scoring-service dans l'annuaire des services (Eureka, discovery-service).

Les services Java s'inscrivent avec le client Spring Cloud Netflix ; scoring-service parle directement l'API REST
d'Eureka, avec la seule bibliothèque standard :

- inscription au démarrage (POST /apps/SCORING-SERVICE), puis renouvellement du bail toutes les 10 s
  (PUT /apps/SCORING-SERVICE/<instance>) ; un bail inconnu (404 : annuaire redémarré, bail expiré) entraîne une
  nouvelle inscription, un annuaire injoignable un nouvel essai au tour suivant ;
- retrait à l'arrêt (DELETE), pour que la gateway cesse aussitôt d'y envoyer des requêtes.

Actif seulement si EUREKA_URL est défini (docker compose). Mot de passe du compte « eureka » : EUREKA_PASSWORD
(fichier .env, jamais versionné). L'adresse annoncée est le nom du service sur le réseau dop-net, comme pour les
services Java (config-repo/application.yml).
"""

from __future__ import annotations

import base64
import json
import logging
import os
import socket
import threading
import urllib.error
import urllib.request

log = logging.getLogger("scoring-service.annuaire")

NOM = "scoring-service"
PORT = 8090


class Annuaire:
    """Inscription d'une instance de scoring-service, tenue à jour par un fil d'exécution en arrière-plan."""

    def __init__(self, url: str, mot_de_passe: str, hote: str = NOM, port: int = PORT,
                 intervalle: float = 10.0, duree_bail: int = 30) -> None:
        self.url = url.rstrip("/")
        self.hote = hote
        self.port = port
        self.app = NOM.upper()
        self.instance_id = f"{hote}:{port}"
        self.intervalle = intervalle
        self.duree_bail = duree_bail
        self.inscrit = False
        self._autorisation = "Basic " + base64.b64encode(f"eureka:{mot_de_passe}".encode()).decode()
        # Jamais de proxy : l'annuaire est sur le réseau isolé des services, le mot de passe n'en sort pas.
        self._ouvreur = urllib.request.build_opener(urllib.request.ProxyHandler({}))
        self._arret = threading.Event()
        self._fil: threading.Thread | None = None

    def instance(self) -> dict:
        """Description de l'instance au format de l'API REST d'Eureka (JSON), réduite aux champs requis."""
        try:
            ip = socket.gethostbyname(self.hote)
        except OSError:
            ip = "127.0.0.1"
        return {
            "instanceId": self.instance_id,
            "hostName": self.hote,
            "app": self.app,
            "ipAddr": ip,
            "vipAddress": NOM,
            "secureVipAddress": NOM,
            "status": "UP",
            "port": {"$": self.port, "@enabled": "true"},
            "securePort": {"$": 443, "@enabled": "false"},
            "dataCenterInfo": {"@class": "com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo", "name": "MyOwn"},
            "leaseInfo": {"renewalIntervalInSecs": int(self.intervalle), "durationInSecs": self.duree_bail},
        }

    def _requete(self, methode: str, chemin: str, corps: dict | None = None) -> int:
        """Code HTTP de la réponse ; URLError si l'annuaire est injoignable."""
        donnees = json.dumps(corps).encode() if corps is not None else None
        requete = urllib.request.Request(self.url + chemin, data=donnees, method=methode)
        requete.add_header("Authorization", self._autorisation)
        requete.add_header("Accept", "application/json")
        if donnees is not None:
            requete.add_header("Content-Type", "application/json")
        try:
            with self._ouvreur.open(requete, timeout=5) as reponse:
                return reponse.status
        except urllib.error.HTTPError as erreur:
            return erreur.code

    def inscrire(self) -> bool:
        statut = self._requete("POST", f"/apps/{self.app}", {"instance": self.instance()})
        self.inscrit = statut in (200, 204)
        if self.inscrit:
            log.info("inscrit dans l'annuaire : %s", self.instance_id)
        else:
            log.warning("inscription refusée par l'annuaire (HTTP %s)", statut)
        return self.inscrit

    def renouveler(self) -> bool:
        statut = self._requete("PUT", f"/apps/{self.app}/{self.instance_id}")
        if statut == 404:
            log.info("bail inconnu de l'annuaire : nouvelle inscription")
            return self.inscrire()
        return statut == 200

    def retirer(self) -> None:
        statut = self._requete("DELETE", f"/apps/{self.app}/{self.instance_id}")
        self.inscrit = False
        log.info("retiré de l'annuaire (HTTP %s)", statut)

    def _boucle(self) -> None:
        while not self._arret.is_set():
            try:
                if self.inscrit:
                    self.renouveler()
                else:
                    self.inscrire()
            except (urllib.error.URLError, OSError) as erreur:
                log.warning("annuaire injoignable (%s) : nouvel essai dans %s s", erreur, self.intervalle)
            self._arret.wait(self.intervalle)

    def demarrer(self) -> None:
        self._arret.clear()
        self._fil = threading.Thread(target=self._boucle, name="annuaire", daemon=True)
        self._fil.start()

    def arreter(self) -> None:
        self._arret.set()
        if self._fil is not None:
            self._fil.join(timeout=10)
        if self.inscrit:
            try:
                self.retirer()
            except (urllib.error.URLError, OSError) as erreur:
                log.warning("retrait de l'annuaire impossible (%s) : le bail expirera seul", erreur)


def annuaire_depuis_environnement(env: dict | None = None) -> Annuaire | None:
    """Annuaire configuré par EUREKA_URL et EUREKA_PASSWORD, ou None hors docker compose (tests, lancement local)."""
    env = os.environ if env is None else env
    url = env.get("EUREKA_URL", "").strip()
    if not url:
        return None
    mot_de_passe = env.get("EUREKA_PASSWORD", "")
    if not mot_de_passe:
        raise RuntimeError("EUREKA_URL est défini mais EUREKA_PASSWORD manque (voir .env.example)")
    return Annuaire(url, mot_de_passe)
