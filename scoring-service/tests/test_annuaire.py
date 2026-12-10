"""S61 - Inscription de scoring-service dans l'annuaire (API REST d'Eureka), contre un faux annuaire local."""

import base64
import json
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import pytest

from app.annuaire import Annuaire, annuaire_depuis_environnement

MOT_DE_PASSE = "mot-de-passe-de-test"


class FauxAnnuaire(ThreadingHTTPServer):
    """Enregistre les requêtes reçues ; refuse un mauvais mot de passe ; oublie les baux sur demande."""

    def __init__(self):
        super().__init__(("127.0.0.1", 0), Gestionnaire)
        self.requetes = []
        self.instances = {}
        self.verrou = threading.Lock()

    @property
    def url(self):
        return f"http://127.0.0.1:{self.server_address[1]}/eureka/"

    def methodes(self):
        with self.verrou:
            return [m for m, _, _ in self.requetes]


class Gestionnaire(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def _repondre(self, code):
        self.send_response(code)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def _traiter(self):
        attendu = "Basic " + base64.b64encode(f"eureka:{MOT_DE_PASSE}".encode()).decode()
        longueur = int(self.headers.get("Content-Length") or 0)
        corps = json.loads(self.rfile.read(longueur)) if longueur else None
        serveur = self.server
        with serveur.verrou:
            serveur.requetes.append((self.command, self.path, corps))
        if self.headers.get("Authorization") != attendu:
            return self._repondre(401)
        if self.command == "POST":
            serveur.instances[corps["instance"]["instanceId"]] = corps["instance"]
            return self._repondre(204)
        instance_id = self.path.rsplit("/", 1)[-1]
        if instance_id not in serveur.instances:
            return self._repondre(404)
        if self.command == "DELETE":
            del serveur.instances[instance_id]
        return self._repondre(200)

    do_POST = do_PUT = do_DELETE = _traiter


@pytest.fixture
def annuaire():
    serveur = FauxAnnuaire()
    fil = threading.Thread(target=serveur.serve_forever, daemon=True)
    fil.start()
    yield serveur
    serveur.shutdown()
    serveur.server_close()


def attendre(condition, delai=5.0):
    fin = time.monotonic() + delai
    while time.monotonic() < fin:
        if condition():
            return True
        time.sleep(0.02)
    return False


def test_registration_sends_the_instance_with_the_registry_password(annuaire):
    client = Annuaire(annuaire.url, MOT_DE_PASSE)
    assert client.inscrire() is True
    methode, chemin, corps = annuaire.requetes[0]
    assert (methode, chemin) == ("POST", "/eureka/apps/SCORING-SERVICE")
    instance = corps["instance"]
    assert instance["instanceId"] == "scoring-service:8090"
    assert instance["hostName"] == "scoring-service"
    assert instance["vipAddress"] == "scoring-service"     # nom utilisé par la gateway : lb://scoring-service
    assert instance["status"] == "UP"
    assert instance["port"] == {"$": 8090, "@enabled": "true"}
    assert instance["dataCenterInfo"]["name"] == "MyOwn"


def test_a_wrong_password_is_refused(annuaire):
    assert Annuaire(annuaire.url, "mauvais").inscrire() is False


def test_lease_renewal_registers_again_when_the_registry_forgot_the_instance(annuaire):
    client = Annuaire(annuaire.url, MOT_DE_PASSE)
    client.inscrire()
    assert client.renouveler() is True
    annuaire.instances.clear()          # annuaire redémarré : bail inconnu
    assert client.renouveler() is True
    assert annuaire.methodes() == ["POST", "PUT", "PUT", "POST"]
    assert "scoring-service:8090" in annuaire.instances


def test_background_loop_registers_renews_then_deregisters_on_stop(annuaire):
    client = Annuaire(annuaire.url, MOT_DE_PASSE, intervalle=0.05)
    client.demarrer()
    assert attendre(lambda: annuaire.methodes().count("PUT") >= 2)
    client.arreter()
    assert annuaire.methodes()[0] == "POST"
    assert annuaire.methodes()[-1] == "DELETE"
    assert annuaire.instances == {}


def test_an_unreachable_registry_is_retried_without_stopping_the_service():
    client = Annuaire("http://127.0.0.1:9/eureka/", MOT_DE_PASSE, intervalle=0.05)   # port 9 : fermé
    client.demarrer()
    time.sleep(0.2)
    assert client._fil.is_alive()
    client.arreter()
    assert client.inscrit is False


def test_registration_is_off_without_eureka_url_and_requires_the_password():
    assert annuaire_depuis_environnement({}) is None
    with pytest.raises(RuntimeError, match="EUREKA_PASSWORD"):
        annuaire_depuis_environnement({"EUREKA_URL": "http://localhost:8761/eureka/"})
    client = annuaire_depuis_environnement({"EUREKA_URL": "http://localhost:8761/eureka/",
                                            "EUREKA_PASSWORD": MOT_DE_PASSE})
    assert client.url == "http://localhost:8761/eureka"
