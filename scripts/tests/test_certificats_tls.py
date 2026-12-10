"""S57 (NF-01) - Certificats TLS de test générés par infra/tls/generer-certificats.sh (service tls-init).

Contenu, droits, garde ou régénération, et une vraie poignée de main TLS 1.3 vérifiée par le module ssl de Python avec
l'autorité générée (chaîne, noms, contraintes de noms de l'autorité).
"""
import shutil
import socket
import ssl
import stat
import subprocess
import tempfile
import threading
import unittest
from pathlib import Path

RACINE = Path(__file__).resolve().parents[2]
SCRIPT = RACINE / "infra" / "tls" / "generer-certificats.sh"
JOUR = 24 * 3600


def openssl(*args: str) -> str:
    return subprocess.run(["openssl", *args], capture_output=True, text=True, check=True).stdout


def expire_avant(certificat: Path, secondes: int) -> bool:
    """Vrai si le certificat expire dans moins de `secondes` (openssl x509 -checkend)."""
    return subprocess.run(["openssl", "x509", "-checkend", str(secondes), "-noout", "-in", str(certificat)],
                          capture_output=True, check=False).returncode == 1


class ServeurTls13:
    """Serveur TLS 1.3 minimal (comme la gateway et nginx) qui répond « ok » à chaque connexion."""

    def __init__(self, certificat: Path, cle: Path):
        self.contexte = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        self.contexte.minimum_version = ssl.TLSVersion.TLSv1_3
        self.contexte.load_cert_chain(certificat, cle)
        self.socket = socket.create_server(("127.0.0.1", 0))
        self.port = self.socket.getsockname()[1]
        threading.Thread(target=self._servir, daemon=True).start()

    def _servir(self) -> None:
        while True:
            try:
                connexion, _ = self.socket.accept()
            except OSError:
                return
            try:
                with self.contexte.wrap_socket(connexion, server_side=True) as s:
                    s.sendall(b"ok")
            except (ssl.SSLError, OSError):
                pass

    def fermer(self) -> None:
        self.socket.close()


def poignee_de_main(port: int, autorite: Path, nom: str) -> tuple[str, bytes]:
    contexte = ssl.create_default_context(cafile=str(autorite))     # cette autorité seulement
    with socket.create_connection(("127.0.0.1", port), timeout=5) as brut:
        with contexte.wrap_socket(brut, server_hostname=nom) as s:
            return s.version(), s.recv(2)


@unittest.skipUnless(shutil.which("openssl"), "openssl est nécessaire pour générer les certificats")
class CertificatsTls(unittest.TestCase):
    def setUp(self):
        self.dossier = Path(tempfile.mkdtemp(prefix="dop-tls-"))
        self.addCleanup(shutil.rmtree, self.dossier)

    def generer(self) -> str:
        return subprocess.run(["sh", str(SCRIPT), str(self.dossier)], capture_output=True, text=True,
                              check=True).stdout

    def contenu(self) -> dict[str, bytes]:
        return {p.name: p.read_bytes() for p in self.dossier.iterdir()}

    def test_fichiers_et_droits_sans_la_cle_de_l_autorite(self):
        self.generer()

        droits = {p.name: stat.S_IMODE(p.stat().st_mode) for p in self.dossier.iterdir()}
        # ca.key n'est pas gardée : personne ne peut signer d'autre certificat avec l'autorité
        self.assertEqual(droits, {"ca.crt": 0o644, "gateway.crt": 0o644, "gateway.key": 0o600,
                                  "frontend.crt": 0o644, "frontend.key": 0o640})

    def test_certificats_de_serveur_signes_par_l_autorite_pour_les_noms_de_la_plateforme(self):
        self.generer()
        autorite = self.dossier / "ca.crt"

        for nom, hote in (("gateway", "api-gateway"), ("frontend", "frontend")):
            certificat = self.dossier / f"{nom}.crt"
            openssl("verify", "-CAfile", str(autorite), "-purpose", "sslserver", str(certificat))
            texte = openssl("x509", "-in", str(certificat), "-noout", "-text")
            self.assertIn(f"DNS:{hote}, DNS:localhost, IP Address:127.0.0.1, IP Address:0:0:0:0:0:0:0:1", texte)
            self.assertIn("prime256v1", texte)                       # clé EC P-256
            self.assertIn("CA:FALSE", texte)
            self.assertIn("TLS Web Server Authentication", texte)
            self.assertFalse(expire_avant(certificat, 396 * JOUR))  # 397 jours : maximum des navigateurs
            self.assertTrue(expire_avant(certificat, 398 * JOUR))

        texte = openssl("x509", "-in", str(autorite), "-noout", "-text")
        self.assertIn("CA:TRUE, pathlen:0", texte)
        self.assertIn("Permitted:", texte)                           # autorité limitée à ces noms
        for nom in ("DNS:localhost", "DNS:api-gateway", "DNS:frontend", "IP:127.0.0.1/255.255.255.255"):
            self.assertIn(nom, texte)

    def test_poignee_de_main_tls13_verifiee_avec_l_autorite_generee(self):
        self.generer()
        autorite = self.dossier / "ca.crt"
        for nom, hotes in (("gateway", ("api-gateway", "localhost", "127.0.0.1")),
                           ("frontend", ("frontend", "localhost"))):
            serveur = ServeurTls13(self.dossier / f"{nom}.crt", self.dossier / f"{nom}.key")
            self.addCleanup(serveur.fermer)
            for hote in hotes:
                self.assertEqual(poignee_de_main(serveur.port, autorite, hote), ("TLSv1.3", b"ok"))
            with self.assertRaises(ssl.SSLCertVerificationError):    # nom absent du certificat
                poignee_de_main(serveur.port, autorite, "example.com")

    def test_un_client_qui_ne_connait_pas_l_autorite_est_refuse(self):
        self.generer()
        autre = Path(tempfile.mkdtemp(prefix="dop-tls-autre-"))
        self.addCleanup(shutil.rmtree, autre)
        subprocess.run(["sh", str(SCRIPT), str(autre)], capture_output=True, check=True)
        serveur = ServeurTls13(self.dossier / "gateway.crt", self.dossier / "gateway.key")
        self.addCleanup(serveur.fermer)

        with self.assertRaises(ssl.SSLCertVerificationError):        # autorité d'une autre installation
            poignee_de_main(serveur.port, autre / "ca.crt", "localhost")

    def test_un_deuxieme_passage_garde_les_certificats_valables(self):
        self.generer()
        avant = self.contenu()

        sortie = self.generer()

        self.assertIn("rien a faire", sortie)
        self.assertEqual(self.contenu(), avant)

    def test_tout_est_regenere_si_un_fichier_manque(self):
        self.generer()
        autorite_avant = (self.dossier / "ca.crt").read_bytes()
        (self.dossier / "frontend.key").unlink()

        sortie = self.generer()

        self.assertIn("nouveaux certificats", sortie)
        self.assertNotEqual((self.dossier / "ca.crt").read_bytes(), autorite_avant)     # nouvelle autorité
        for nom in ("gateway", "frontend"):
            openssl("verify", "-CAfile", str(self.dossier / "ca.crt"), str(self.dossier / f"{nom}.crt"))

    def test_tout_est_regenere_a_moins_de_30_jours_de_l_expiration(self):
        self.generer()
        autorite_avant = (self.dossier / "ca.crt").read_bytes()
        # le certificat de la gateway est remplacé par un certificat qui expire dans 10 jours
        openssl("req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:P-256", "-nodes", "-days", "10",
                "-subj", "/CN=api-gateway", "-keyout", str(self.dossier / "gateway.key"),
                "-out", str(self.dossier / "gateway.crt"))

        sortie = self.generer()

        self.assertIn("nouveaux certificats", sortie)
        self.assertNotEqual((self.dossier / "ca.crt").read_bytes(), autorite_avant)
        self.assertFalse(expire_avant(self.dossier / "gateway.crt", 300 * JOUR))


if __name__ == "__main__":
    unittest.main()
