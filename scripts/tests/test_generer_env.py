"""Tests de scripts/generer-env.py (S76, DODP-90), bibliothèque standard seulement.

    python3 -m unittest discover -s scripts/tests -v

- Le vrai .env.example est entièrement connu du générateur : une variable ajoutée sans être déclarée (secret ou valeur
  reprise) fait échouer ce test avant de bloquer la DAST ou une installation.
- Création : droits 600, aucune valeur de DEV, formats attendus par les services, deux installations jamais pareilles,
  aucun écrasement, aucune valeur affichée.
- Vérification et complément d'un .env existant (CRLF, guillemets, variables manquantes, vides ou mal formées).
- La DAST prépare son .env avec la commande du guide de déploiement.
"""
from __future__ import annotations

import base64
import contextlib
import importlib.util
import io
import os
import re
import stat
import tempfile
import unittest
from pathlib import Path

RACINE = Path(__file__).resolve().parents[2]
_spec = importlib.util.spec_from_file_location("generer_env", RACINE / "scripts" / "generer-env.py")
ge = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ge)

MODELE = RACINE / ".env.example"
ADMIN = re.compile(r"^([A-HJ-NP-Za-km-z2-9]{4}-){3}[A-HJ-NP-Za-km-z2-9]{4}$")
# Valeur choisie à la main par une équipe (factice, sans entropie : rien à signaler pour gitleaks).
CHOISIE = "valeur-choisie-par-l-equipe-" + "x" * 20


def valeurs(chemin: Path) -> dict[str, str]:
    return ge.lire(chemin).valeurs


def lancer(*args: str) -> tuple[int, str]:
    sortie = io.StringIO()
    with contextlib.redirect_stdout(sortie), contextlib.redirect_stderr(sortie):
        code = ge.main(list(args))
    return code, sortie.getvalue()


class ModeleConnu(unittest.TestCase):
    def test_chaque_variable_du_modele_a_un_traitement(self):
        modele = ge.lire(MODELE)
        self.assertGreaterEqual(len(modele.valeurs), 20)
        sortes = ge.natures(modele)   # lève Erreur pour une variable inconnue
        self.assertEqual(set(sortes), set(modele.valeurs))

    def test_reprises_et_facultatives_existent_dans_le_modele(self):
        modele = ge.lire(MODELE)
        self.assertEqual(set(ge.REPRISES) - set(modele.valeurs), set(), "variable reprise absente de .env.example")
        self.assertLessEqual(ge.FACULTATIVES, set(ge.REPRISES))

    def test_variable_inconnue_arrete_sans_rien_ecrire(self):
        with tempfile.TemporaryDirectory() as d:
            modele = Path(d) / "modele"
            modele.write_text("JWT_SECRET=x\nNOUVEAU_JETON_API=abc\n", encoding="utf-8")
            code, sortie = lancer("--modele", str(modele), "--fichier", str(Path(d) / ".env"))
            self.assertEqual(code, 1)
            self.assertIn("NOUVEAU_JETON_API", sortie)
            self.assertFalse((Path(d) / ".env").exists())


class Creation(unittest.TestCase):
    def setUp(self):
        self._dossier = tempfile.TemporaryDirectory()
        self.dossier = Path(self._dossier.name)
        self.env = self.dossier / ".env"

    def tearDown(self):
        self._dossier.cleanup()

    def test_fichier_complet_et_formats_attendus(self):
        code, _ = lancer("--fichier", str(self.env))
        self.assertEqual(code, 0)
        modele, genere = valeurs(MODELE), valeurs(self.env)
        self.assertEqual(list(genere), list(modele), "mêmes variables, dans le même ordre")
        for nom, v in genere.items():
            sorte = ge.nature(nom)
            with self.subTest(nom=nom):
                if sorte == "reprise":
                    self.assertEqual(v, modele[nom])
                    continue
                self.assertNotEqual(v, modele[nom], "valeur de DEV recopiée")
                if sorte == "cle":
                    self.assertEqual(len(base64.b64decode(v, validate=True)), 32)
                elif sorte == "jwt":
                    self.assertRegex(v, r"^[0-9a-f]{64}$")
                elif sorte == "admin":
                    self.assertRegex(v, ADMIN)
                    self.assertTrue(any(c.isupper() for c in v) and any(c.islower() for c in v)
                                    and any(c.isdigit() for c in v))
                else:
                    self.assertRegex(v, r"^[0-9a-f]{48}$")
        self.assertEqual(lancer("--fichier", str(self.env), "--verifier")[0], 0)

    @unittest.skipUnless(os.name == "posix", "droits POSIX")
    def test_droits_600(self):
        lancer("--fichier", str(self.env))
        self.assertEqual(stat.S_IMODE(self.env.stat().st_mode), 0o600)

    def test_deux_installations_ont_des_secrets_differents(self):
        autre = self.dossier / "autre.env"
        lancer("--fichier", str(self.env))
        lancer("--fichier", str(autre))
        a, b = valeurs(self.env), valeurs(autre)
        for nom in a:
            if ge.nature(nom) != "reprise":
                self.assertNotEqual(a[nom], b[nom], nom)

    def test_aucune_valeur_affichee(self):
        _, sortie = lancer("--fichier", str(self.env))
        _, sortie_verif = lancer("--fichier", str(self.env), "--verifier")
        for nom, v in valeurs(self.env).items():
            if ge.nature(nom) != "reprise":
                self.assertNotIn(v, sortie + sortie_verif, nom)

    def test_refuse_d_ecraser(self):
        self.env.write_text("JWT_SECRET=deja-la\n", encoding="utf-8")
        code, sortie = lancer("--fichier", str(self.env))
        self.assertEqual(code, 1)
        self.assertIn("existe déjà", sortie)
        self.assertEqual(self.env.read_text(encoding="utf-8"), "JWT_SECRET=deja-la\n")

    def test_commentaires_sans_mention_de_dev(self):
        lancer("--fichier", str(self.env))
        texte = self.env.read_text(encoding="utf-8")
        self.assertNotIn("DEV uniquement", texte)
        self.assertNotIn("cp .env.example .env", texte)
        self.assertIn("Ne jamais versionner", texte)


class Verification(unittest.TestCase):
    def setUp(self):
        self._dossier = tempfile.TemporaryDirectory()
        self.env = Path(self._dossier.name) / ".env"
        lancer("--fichier", str(self.env))
        self.bon = valeurs(self.env)

    def tearDown(self):
        self._dossier.cleanup()

    def ecrire(self, remplacements: dict[str, str | None], fin: str = "\n") -> None:
        lignes = []
        for nom, v in self.bon.items():
            nouveau = remplacements.get(nom, v)
            if nouveau is not None:
                lignes.append(f"{nom}={nouveau}")
        self.env.write_text(fin.join(lignes) + fin, encoding="utf-8", newline="")
        self.env.chmod(0o600)

    def test_erreurs_par_nom_sans_valeur(self):
        dev = valeurs(MODELE)
        self.ecrire({
            "JWT_SECRET": dev["JWT_SECRET"],                       # valeur de DEV
            "MFA_ENCRYPTION_KEY": base64.b64encode(b"court").decode(),   # pas 32 octets
            "AUTH_DB_PASSWORD": None,                              # absente
            "RABBITMQ_PASSWORD": "",                               # vide
            "EUREKA_PASSWORD": "mot@de:passe/avec-des-caracteres",  # interdit dans une adresse
            "RECONCILIATION_SERVICE_PASSWORD": "trop-court",       # moins de 16 caractères
        })
        code, sortie = lancer("--fichier", str(self.env), "--verifier")
        self.assertEqual(code, 1)
        for nom in ("JWT_SECRET", "MFA_ENCRYPTION_KEY", "AUTH_DB_PASSWORD", "RABBITMQ_PASSWORD", "EUREKA_PASSWORD",
                    "RECONCILIATION_SERVICE_PASSWORD"):
            self.assertIn(f"ERREUR - {nom} :", sortie)
        self.assertIn("6 erreur(s)", sortie)
        for secret in (dev["JWT_SECRET"], "mot@de:passe", "trop-court"):
            self.assertNotIn(secret, sortie)

    def test_facultatives_vides_acceptees(self):
        self.ecrire({"SMTP_HOST": "", "RECEPISSE_KEYSTORE_BASE64": "", "RECEPISSE_KEYSTORE_PASSWORD": ""})
        self.assertEqual(lancer("--fichier", str(self.env), "--verifier")[0], 0)

    def test_crlf_guillemets_et_commentaire_de_fin(self):
        self.ecrire({"JWT_SECRET": f'"{self.bon["JWT_SECRET"]}"',
                     "AUTH_DB_PASSWORD": f"{self.bon['AUTH_DB_PASSWORD']} # mot de passe de la base"}, fin="\r\n")
        code, sortie = lancer("--fichier", str(self.env), "--verifier")
        self.assertEqual(code, 0, sortie)

    def test_variable_inconnue_signalee_sans_bloquer(self):
        self.env.write_text(self.env.read_text(encoding="utf-8") + "DB_PASSWORD=ancienne\nRATE_LIMIT_BURST_CAPACITY=40\n",
                            encoding="utf-8")
        code, sortie = lancer("--fichier", str(self.env), "--verifier")
        self.assertEqual(code, 0)
        self.assertIn("AVERTISSEMENT - DB_PASSWORD", sortie)
        self.assertNotIn("RATE_LIMIT_BURST_CAPACITY", sortie, "variable facultative du modèle (en commentaire)")

    @unittest.skipUnless(os.name == "posix", "droits POSIX")
    def test_droits_trop_ouverts_signales(self):
        self.env.chmod(0o644)
        code, sortie = lancer("--fichier", str(self.env), "--verifier")
        self.assertEqual(code, 0)
        self.assertIn("chmod 600", sortie)

    def test_fichier_absent(self):
        self.env.unlink()
        code, sortie = lancer("--fichier", str(self.env), "--verifier")
        self.assertEqual(code, 1)
        self.assertIn("introuvable", sortie)


class Complement(unittest.TestCase):
    def setUp(self):
        self._dossier = tempfile.TemporaryDirectory()
        self.env = Path(self._dossier.name) / ".env"

    def tearDown(self):
        self._dossier.cleanup()

    def test_ajoute_seulement_les_manquantes(self):
        self.env.write_text(f"JWT_SECRET={CHOISIE}\r\nRABBITMQ_USER=autre\r\n",
                            encoding="utf-8", newline="")
        code, sortie = lancer("--fichier", str(self.env), "--completer")
        self.assertEqual(code, 0)
        apres = valeurs(self.env)
        self.assertEqual(apres["JWT_SECRET"], CHOISIE)
        self.assertEqual(apres["RABBITMQ_USER"], "autre")
        self.assertEqual(set(apres), set(valeurs(MODELE)))
        self.assertRegex(apres["AUTH_DB_PASSWORD"], r"^[0-9a-f]{48}$")
        self.assertIn("password authentication failed", sortie, "rappel : PostgreSQL ne relit pas ses mots de passe")
        self.assertNotIn(apres["AUTH_DB_PASSWORD"], sortie)
        brut = self.env.read_bytes()
        self.assertEqual(brut.count(b"\n"), brut.count(b"\r\n"), "fin de ligne du fichier conservée (CRLF)")
        self.assertEqual(lancer("--fichier", str(self.env), "--completer")[1].count("rien à ajouter"), 1)

    def test_commentaire_du_modele_recopie(self):
        self.env.write_text(f"JWT_SECRET={CHOISIE}", encoding="utf-8")
        lancer("--fichier", str(self.env), "--completer")
        texte = self.env.read_text(encoding="utf-8")
        self.assertIn(f"JWT_SECRET={CHOISIE}\n", texte, "fin de ligne ajoutée")
        self.assertIn("16 a 72 caracteres", texte)   # explication de RECONCILIATION_SERVICE_PASSWORD
        self.assertNotIn("DEV uniquement", texte)

    def test_cree_le_fichier_s_il_manque(self):
        self.assertEqual(lancer("--fichier", str(self.env), "--completer")[0], 0)
        self.assertEqual(lancer("--fichier", str(self.env), "--verifier")[0], 0)


class UtiliseParLaCiEtLeGuide(unittest.TestCase):
    def test_la_dast_prepare_son_env_comme_le_guide(self):
        dast = (RACINE / ".github" / "workflows" / "dast.yml").read_text(encoding="utf-8")
        etape = dast[dast.index("- name: Preparer l'environnement"):dast.index("- name: Demarrer la stack")]
        self.assertIn("python3 scripts/generer-env.py\n", etape)
        self.assertIn("python3 scripts/generer-env.py --verifier", etape)
        self.assertNotIn("sed -i", etape, "plus de valeurs remplacées à la main")

    def test_le_guide_et_le_readme_donnent_la_commande(self):
        for doc in ("docs/guide-deploiement.md", "README.md"):
            with self.subTest(doc=doc):
                self.assertIn("python3 scripts/generer-env.py", (RACINE / doc).read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
