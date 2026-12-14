"""Tests du scénario de démonstration de la soutenance (S78, DODP-92), bibliothèque standard seulement.

    python3 -m unittest discover -s scripts/tests -v

Le scénario (docs/scenario-demo.md) doit rester rejouable à l'identique :
- chaque libellé d'interface cité entre « » existe dans les textes français du frontend ;
- les comptes et les témoins cités sont ceux que crée scripts/donnees-synthetiques.py, avec leurs écarts ;
- les commandes lancent des scripts qui existent et suivent le guide de déploiement ;
- le déroulé tient en 12 minutes et la grille de répétition couvre chaque scène.
"""
from __future__ import annotations

import importlib.util
import re
import sys
import unittest
from pathlib import Path

RACINE = Path(__file__).resolve().parents[2]
SCENARIO = RACINE / "docs" / "scenario-demo.md"
TEXTES_FR = RACINE / "frontend" / "src" / "i18n" / "fr.ts"
GUIDE = RACINE / "docs" / "guide-deploiement.md"

_spec = importlib.util.spec_from_file_location("donnees_synthetiques_s78", RACINE / "scripts" / "donnees-synthetiques.py")
ds = importlib.util.module_from_spec(_spec)
sys.modules[_spec.name] = ds      # requis par dataclasses avant l'exécution du module
_spec.loader.exec_module(ds)

LIBELLE = re.compile(r"«\s*([^»\s][^»]*?)\s*»")   # « » vide (phrase d'explication) ignoré
COURRIEL = re.compile(r"[a-z0-9._-]+@dop-demo\.test")
SCRIPT_LANCE = re.compile(r"(?:^|[\s(])(?:\./)?(scripts/[\w.-]+\.(?:py|sh))")
SCENE_MINUTEE = re.compile(r"^\| (\d)\. [^|]+\| (\d+(?:,\d+)?) min \|", re.MULTILINE)
CHAINE_TS = re.compile(r"'((?:[^'\\\n]|\\.)*)'|\"((?:[^\"\\\n]|\\.)*)\"")


def scenario() -> str:
    return SCENARIO.read_text(encoding="utf-8")


def textes_interface() -> set[str]:
    """Chaînes littérales des textes français du frontend (valeurs des clés de traduction)."""
    return {simple or double for simple, double in CHAINE_TS.findall(TEXTES_FR.read_text(encoding="utf-8"))}


def blocs_de_code(texte: str) -> str:
    return "\n".join(re.findall(r"^```[^\n]*\n(.*?)^```", texte, flags=re.DOTALL | re.MULTILINE))


def temoins_par_courriel() -> dict[str, dict]:
    return {f"{ds.sans_accents(t['prenom'])}.{ds.sans_accents(t['nom'])}.temoin@{ds.DOMAINE}": t for t in ds.TEMOINS}


class LibellesDeLInterface(unittest.TestCase):
    def test_chaque_libelle_cite_existe_dans_l_interface(self):
        cites = set(LIBELLE.findall(scenario()))
        self.assertGreaterEqual(len(cites), 20, "le scénario cite trop peu de libellés : la lecture a-t-elle échoué ?")
        absents = sorted(cites - textes_interface())
        self.assertEqual(absents, [], "libellés du scénario absents de frontend/src/i18n/fr.ts")

    def test_la_lecture_des_textes_reconnait_les_deux_guillemets(self):
        textes = textes_interface()
        self.assertIn("Ouvrir l'examen", textes)          # chaîne entre guillemets doubles
        self.assertIn("Faux positif", textes)             # chaîne entre apostrophes


class ComptesEtTemoins(unittest.TestCase):
    def test_les_courriels_cites_sont_crees_par_le_script_de_donnees(self):
        connus = set(temoins_par_courriel()) | {f"magistrat.{ds.sans_accents('CRC_RABAT')}@{ds.DOMAINE}"}
        cites = set(COURRIEL.findall(scenario()))
        self.assertTrue(cites)
        self.assertEqual(sorted(cites - connus), [], "comptes du scénario inconnus de scripts/donnees-synthetiques.py")

    def test_les_temoins_sont_du_ressort_du_magistrat_cite(self):
        self.assertIn("magistrat.crc_rabat@dop-demo.test", scenario())
        for agent in ds.generer_temoins(ds.date(2026, 12, 1)):
            self.assertEqual(agent.ressort, "CRC_RABAT", agent.email)

    def test_les_ecarts_annonces_sont_ceux_des_temoins(self):
        texte, par_nom = scenario(), {f"{t['prenom']} {t['nom']}": t for t in ds.TEMOINS}
        attendus = {"Hicham Lahlou": 3, "Imane Tazi": 1, "Omar Berrada": 1, "Karim Chraibi": 1, "Soufiane Errami": 1,
                    "Nadia Alaoui": 0}
        for nom, ecarts in attendus.items():
            with self.subTest(temoin=nom):
                self.assertIn(nom, texte)
                self.assertEqual(par_nom[nom]["ecarts"], ecarts)
        self.assertIn("homonyme", par_nom["Soufiane Errami"]["situation"])
        for nature in ("Témara", "Classe G", "revenus"):
            self.assertIn(nature, par_nom["Hicham Lahlou"]["situation"])


class CommandesEtDeroule(unittest.TestCase):
    def test_les_commandes_lancent_des_scripts_qui_existent(self):
        scripts = set(SCRIPT_LANCE.findall(blocs_de_code(scenario())))
        self.assertTrue(scripts)
        self.assertEqual({s for s in scripts if not (RACINE / s).is_file()}, set())

    def test_le_chargement_des_donnees_suit_le_guide(self):
        commande = "python3 scripts/donnees-synthetiques.py --env-file .env --temoins"
        self.assertIn(commande, scenario())
        self.assertIn(commande, GUIDE.read_text(encoding="utf-8"))

    def test_le_deroule_tient_en_douze_minutes(self):
        scenes = SCENE_MINUTEE.findall(scenario())
        self.assertEqual([int(n) for n, _ in scenes], list(range(6)))
        self.assertAlmostEqual(sum(float(d.replace(",", ".")) for _, d in scenes), 12.0)

    def test_chaque_scene_est_detaillee_et_repetee(self):
        texte = scenario()
        grille = texte[texte.index("## 4. Répétition générale"):]
        for n in range(6):
            with self.subTest(scene=n):
                self.assertRegex(texte, rf"\n### Scène {n}\. ")
                self.assertIn(f"\n| Scène {n} |", grille)


if __name__ == "__main__":
    unittest.main()
