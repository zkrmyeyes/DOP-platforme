"""Tests des quality gates (S55, DODP-69), bibliothèque standard seulement.

    python3 -m unittest discover -s scripts/tests -v

- Fichiers versionnés : rulesets de main et develop, vérifications requises identiques aux jobs lancés sur les pull
  requests (un job renommé ou ajouté sans mise à jour des règles bloquerait toutes les PR, ou ne serait pas exigé),
  README, seuils bloquants (ZAP, SonarCloud, SCA), Dependabot.
- scripts/regles-github.py contre un faux GitHub en mémoire, puis contre un faux exécutable « gh » : aucun appel
  réseau.
"""
from __future__ import annotations

import contextlib
import copy
import importlib.util
import io
import json
import os
import re
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest import mock

RACINE = Path(__file__).resolve().parents[2]
WORKFLOWS = RACINE / ".github" / "workflows"
RULESETS = RACINE / ".github" / "rulesets"
GITHUB_ACTIONS = 15368   # identifiant de l'application GitHub Actions : seul un job Actions peut fournir le statut
# Jobs lancés sur les pull requests mais volontairement non exigés (aucun aujourd'hui) : nom exact -> raison
NON_EXIGES: dict[str, str] = {}

_spec = importlib.util.spec_from_file_location("regles_github", RACINE / "scripts" / "regles-github.py")
rg = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(rg)


def lire_workflow(texte: str) -> tuple[dict[str, dict], list[str]]:
    """(déclencheurs, noms des jobs) d'un workflow écrit en YAML « en blocs », comme ceux du dépôt."""
    section, evenement, liste = None, None, None
    declencheurs: dict[str, dict] = {}
    jobs: list[str] = []
    for brute in texte.splitlines():
        if not brute.strip() or brute.lstrip().startswith("#"):
            continue
        indent = len(brute) - len(brute.lstrip(" "))
        ligne = brute.strip()
        if indent == 0:
            section, evenement, liste = ligne.split(":", 1)[0].strip("'\""), None, None
            continue
        if section == "on":
            if indent == 2:
                evenement, liste = ligne.split(":", 1)[0], None
                declencheurs[evenement] = {}
            elif indent == 4 and evenement:
                cle, _, valeur = ligne.partition(":")
                valeur = valeur.strip()
                if valeur.startswith("["):
                    declencheurs[evenement][cle] = [v.strip(" '\"") for v in valeur.strip("[]").split(",") if v.strip()]
                    liste = None
                elif valeur:
                    declencheurs[evenement][cle] = valeur
                    liste = None
                else:
                    declencheurs[evenement][cle] = []
                    liste = declencheurs[evenement][cle]
            elif indent > 4 and liste is not None and ligne.startswith("- "):
                liste.append(ligne[2:].strip(" '\""))
        elif section == "jobs" and indent == 4 and ligne.startswith("name:"):
            jobs.append(ligne.partition(":")[2].strip().strip("'\""))
    return declencheurs, jobs


def regle(ruleset: dict, type_: str) -> dict:
    trouvees = [r for r in ruleset["rules"] if r["type"] == type_]
    if len(trouvees) != 1:
        raise AssertionError(f"{ruleset['name']} : {len(trouvees)} règle(s) {type_}")
    return trouvees[0].get("parameters", {})


def jobs_des_pull_requests() -> dict[str, str]:
    """nom du job -> fichier, pour chaque workflow lancé sur les pull requests vers main et develop."""
    jobs: dict[str, str] = {}
    for wf in sorted(WORKFLOWS.glob("*.yml")):
        declencheurs, noms = lire_workflow(wf.read_text(encoding="utf-8"))
        pr = declencheurs.get("pull_request")
        if pr is None:
            continue
        for nom in noms:
            if nom in jobs:
                raise AssertionError(f"job « {nom} » défini dans {jobs[nom]} et {wf.name} : statut ambigu")
            jobs[nom] = wf.name
    return jobs


class LectureDesWorkflows(unittest.TestCase):
    def test_lecteur_sur_un_exemple(self):
        texte = """name: x
on:
  push:
    branches: [main, develop]
    paths:
      - 'frontend/**'
  pull_request:
    branches:
      - main
      - 'develop'
jobs:
  a:
    name: Premier job
    runs-on: ubuntu-latest
    steps:
      - name: pas un job
        with:
          name: pas un job non plus
  b:
    name: 'Second job'
"""
        declencheurs, jobs = lire_workflow(texte)
        self.assertEqual(declencheurs["push"], {"branches": ["main", "develop"], "paths": ["frontend/**"]})
        self.assertEqual(declencheurs["pull_request"], {"branches": ["main", "develop"]})
        self.assertEqual(jobs, ["Premier job", "Second job"])


class ReglesVersionnees(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.regles = {r["name"]: r for r in rg.charger(RULESETS)}
        cls.main = next(r for r in cls.regles.values() if r["conditions"]["ref_name"]["include"] == ["refs/heads/main"])
        cls.develop = next(r for r in cls.regles.values()
                           if r["conditions"]["ref_name"]["include"] == ["refs/heads/develop"])

    def test_deux_rulesets_actifs_sans_contournement(self):
        self.assertEqual(len(self.regles), 2)
        for r in self.regles.values():
            with self.subTest(r["name"]):
                self.assertEqual(r["target"], "branch")
                self.assertEqual(r["enforcement"], "active")
                self.assertEqual(r["bypass_actors"], [], "aucun contournement, administrateurs compris")
                self.assertEqual(r["conditions"]["ref_name"]["exclude"], [])
                regle(r, "deletion")           # branche non supprimable
                regle(r, "non_fast_forward")   # pas de force-push

    def test_main_exige_une_relecture(self):
        pr = regle(self.main, "pull_request")
        self.assertGreaterEqual(pr["required_approving_review_count"], 1)
        self.assertTrue(pr["dismiss_stale_reviews_on_push"], "un nouveau push retire les approbations")
        self.assertTrue(pr["required_review_thread_resolution"])
        # develop -> main par commit de fusion : un squash ferait diverger main de develop (conflits ensuite)
        self.assertEqual(pr["allowed_merge_methods"], ["merge"])

    def test_develop_exige_une_pull_request(self):
        pr = regle(self.develop, "pull_request")
        self.assertEqual(pr["required_approving_review_count"], 0)
        self.assertNotIn("rebase", pr["allowed_merge_methods"])

    def test_verifications_requises_identiques_aux_jobs_des_pull_requests(self):
        jobs = set(jobs_des_pull_requests()) - set(NON_EXIGES)
        self.assertGreaterEqual(len(jobs), 13)
        for r in (self.main, self.develop):
            with self.subTest(r["name"]):
                statuts = regle(r, "required_status_checks")
                contextes = [c["context"] for c in statuts["required_status_checks"]]
                self.assertEqual(len(contextes), len(set(contextes)), "vérification en double")
                self.assertEqual(set(contextes) - jobs, set(), "vérification exigée qu'aucun job ne fournit")
                self.assertEqual(jobs - set(contextes), set(), "job lancé sur les PR mais non exigé")
                self.assertEqual({c.get("integration_id") for c in statuts["required_status_checks"]},
                                 {GITHUB_ACTIONS})

    def test_chaque_workflow_tourne_sur_toutes_les_pull_requests(self):
        for wf in sorted(WORKFLOWS.glob("*.yml")):
            with self.subTest(wf.name):
                declencheurs, jobs = lire_workflow(wf.read_text(encoding="utf-8"))
                self.assertTrue(jobs, "aucun job lu")
                pr = declencheurs.get("pull_request")
                self.assertIsNotNone(pr, "workflow non lancé sur les pull requests")
                self.assertLessEqual({"main", "develop"}, set(pr.get("branches", ["main", "develop"])))
                # un filtre de chemins laisserait la vérification exigée sans statut : PR bloquée
                for filtre in ("paths", "paths-ignore", "branches-ignore"):
                    self.assertNotIn(filtre, pr)

    def test_readme_documente_les_regles(self):
        texte = (RACINE / "README.md").read_text(encoding="utf-8")
        self.assertIn("## Règles de contribution et quality gates", texte)
        section = texte.split("## Règles de contribution et quality gates", 1)[1].split("\n## ", 1)[0]
        for nom in jobs_des_pull_requests():
            self.assertIn(f"`{nom}`", section, f"vérification « {nom} » absente du README")
        for attendu in (".zap/rules.tsv", "regles-github.py", "1 relecture", "CVSS"):
            self.assertIn(attendu, section)

    def test_modele_de_pull_request(self):
        texte = (RACINE / ".github" / "pull_request_template.md").read_text(encoding="utf-8")
        for attendu in ("## Ticket", "Pipeline", "relecture", ".zap/rules.tsv"):
            self.assertIn(attendu, texte)


class SeuilsBloquants(unittest.TestCase):
    ACTIONS = frozenset({"IGNORE", "WARN", "FAIL"})

    @classmethod
    def setUpClass(cls):
        cls.zap = {}
        for ligne in (RACINE / ".zap" / "rules.tsv").read_text(encoding="utf-8").splitlines():
            if not ligne.strip() or ligne.startswith("#"):
                continue
            champs = ligne.split("\t")
            if len(champs) != 3:
                raise AssertionError(f"ligne ZAP sans ses 3 colonnes séparées par des tabulations : {ligne!r}")
            id_, action, commentaire = champs
            if id_ in cls.zap:
                raise AssertionError(f"règle ZAP {id_} en double")
            cls.zap[id_] = (action, commentaire)

    def test_regles_zap_bien_formees(self):
        for id_, (action, commentaire) in self.zap.items():
            with self.subTest(id_):
                self.assertRegex(id_, r"^\d+$")
                self.assertIn(action, self.ACTIONS)
                self.assertRegex(commentaire, r"^\(.+\)")
                if action != "FAIL":
                    # une règle affaiblie doit dire pourquoi (texte après le nom de la règle)
                    self.assertRegex(commentaire, r"\)\s+\S.{10,}", "IGNORE ou WARN sans justification")

    def test_regles_zap_bloquantes(self):
        bloquantes = {i for i, (a, _) in self.zap.items() if a == "FAIL"}
        self.assertGreaterEqual(len(bloquantes), 40)
        essentielles = {"10020", "10021", "10038", "10055", "10098", "10010", "10011", "10054", "10036", "10037",
                        "10062", "90022", "2", "10040", "10202"}
        self.assertEqual(essentielles - bloquantes, set())
        self.assertNotEqual(self.zap.get("10116", ("WARN",))[0], "FAIL", "dépend de la version de ZAP")

    def test_zap_bloque_le_job_dast(self):
        texte = (WORKFLOWS / "dast.yml").read_text(encoding="utf-8")
        etape = texte.split("uses: zaproxy/action-baseline@", 1)[1].split("\n      - ", 1)[0]
        self.assertIn("rules_file_name: '.zap/rules.tsv'", etape)
        self.assertRegex(etape, r"\n\s+fail_action: true\n", "sans fail_action, l'action reste verte")
        self.assertRegex(etape, r"cmd_options: '[^']*-I", "-I : seules les règles FAIL bloquent")

    def test_seuils_sonar_et_sca(self):
        self.assertIn("-Dsonar.qualitygate.wait=true", (WORKFLOWS / "sonar.yml").read_text(encoding="utf-8"))
        sca = (WORKFLOWS / "security-sca.yml").read_text(encoding="utf-8")
        self.assertRegex(sca, r"DC_FAIL_CVSS: '\d+'")
        self.assertRegex(sca, r"TRIVY_FAIL_SEVERITY: 'CRITICAL'")
        self.assertIn("npm audit --audit-level=high", (WORKFLOWS / "frontend.yml").read_text(encoding="utf-8"))

    def test_dependabot_cible_develop(self):
        texte = (RACINE / ".github" / "dependabot.yml").read_text(encoding="utf-8")
        blocs = texte.split("- package-ecosystem:")[1:]
        self.assertTrue(blocs)
        for bloc in blocs:
            with self.subTest(bloc.split()[0]):
                self.assertIn("target-branch: develop", bloc)


class FauxGitHub:
    """API des rulesets en mémoire ; renvoie, comme GitHub, des champs que les fichiers n'ont pas."""

    def __init__(self, rulesets: list[dict] | None = None):
        self.rulesets = {r["id"]: copy.deepcopy(r) for r in rulesets or []}
        self.appels: list[tuple[str, str]] = []
        self.suivant = 100

    def api(self, methode, chemin, corps=None):
        self.appels.append((methode, chemin))
        m = re.fullmatch(r"repos/o/r/rulesets(?:/(\d+))?(\?per_page=100&includes_parents=false)?", chemin)
        if not m:
            raise AssertionError(f"appel inattendu : {methode} {chemin}")
        id_ = int(m.group(1)) if m.group(1) else None
        if methode == "GET" and id_ is None:
            return [{"id": i, "name": r["name"], "enforcement": r["enforcement"], "source": "o/r"}
                    for i, r in self.rulesets.items()]
        if methode == "GET":
            return self.vue(self.rulesets[id_])
        if methode == "POST":
            self.suivant += 1
            id_ = self.suivant
        self.rulesets[id_] = dict(copy.deepcopy(corps), id=id_)
        return self.vue(self.rulesets[id_])

    @staticmethod
    def vue(r: dict) -> dict:
        v = copy.deepcopy(r)
        v.update(source_type="Repository", source="o/r", node_id="RRS_x", current_user_can_bypass="never")
        for regle_ in v.get("rules", []):
            if regle_["type"] == "pull_request":
                regle_["parameters"]["required_reviewers"] = []
            if regle_["type"] == "required_status_checks":
                regle_["parameters"].pop("do_not_enforce_on_create", None)
        return v


def executer(argv, gh) -> tuple[int, str, str]:
    sortie, erreurs = io.StringIO(), io.StringIO()
    with contextlib.redirect_stdout(sortie), contextlib.redirect_stderr(erreurs):
        code = rg.main(argv, gh=gh)
    return code, sortie.getvalue(), erreurs.getvalue()


class Script(unittest.TestCase):
    def setUp(self):
        self.regles = rg.charger(RULESETS)

    def test_verifier_signale_les_rulesets_absents(self):
        gh = FauxGitHub([{"id": 7, "name": "zkr", "enforcement": "disabled", "rules": []}])
        code, sortie, _ = executer(["verifier", "--depot", "o/r"], gh)
        self.assertEqual(code, 1)
        self.assertEqual(sortie.count("ABSENT"), 2)
        self.assertIn("non gérés par ce script : zkr (disabled)", sortie)
        self.assertTrue(all(m == "GET" for m, _ in gh.appels))

    def test_appliquer_cree_puis_verifie(self):
        gh = FauxGitHub()
        code, sortie, _ = executer(["appliquer", "--depot", "o/r"], gh)
        self.assertEqual(code, 0, sortie)
        self.assertEqual([m for m, _ in gh.appels].count("POST"), 2)
        self.assertEqual(sortie.count("OK     "), 2)
        self.assertIn("PR + 1 relecture(s)", sortie)
        # deuxième passage : mise à jour des mêmes rulesets, jamais de doublon
        code, sortie, _ = executer(["appliquer", "--depot", "o/r"], gh)
        self.assertEqual(code, 0, sortie)
        self.assertEqual(len(gh.rulesets), 2)
        self.assertEqual([m for m, _ in gh.appels].count("PUT"), 2)

    def test_appliquer_met_a_jour_sans_toucher_aux_autres(self):
        ecart = copy.deepcopy(next(r for r in self.regles if "main" in r["name"]))
        ecart["id"] = 41
        ecart["enforcement"] = "disabled"
        statuts = next(r for r in ecart["rules"] if r["type"] == "required_status_checks")["parameters"]
        retire = statuts["required_status_checks"].pop()["context"]
        autre = {"id": 7, "name": "zkr", "enforcement": "disabled", "rules": [{"type": "deletion"}]}
        gh = FauxGitHub([ecart, autre])

        code, sortie, _ = executer(["verifier", "--depot", "o/r"], gh)
        self.assertEqual(code, 1)
        self.assertIn("application : attendu active, trouvé disabled", sortie)
        self.assertIn(retire, sortie)

        code, sortie, _ = executer(["appliquer", "--depot", "o/r"], gh)
        self.assertEqual(code, 0, sortie)
        self.assertIn(("PUT", "repos/o/r/rulesets/41"), gh.appels)
        self.assertEqual(gh.rulesets[7], autre, "ruleset non géré modifié")

    def test_simulation_n_envoie_rien(self):
        gh = FauxGitHub()
        code, sortie, _ = executer(["appliquer", "--simulation", "--depot", "o/r"], gh)
        self.assertEqual(code, 0)
        self.assertEqual(sortie.count("[simulation] création"), 2)
        self.assertEqual({m for m, _ in gh.appels}, {"GET"})
        self.assertEqual(gh.rulesets, {})

    def test_ecarts_detectes_sur_chaque_parametre(self):
        attendu = next(r for r in self.regles if "main" in r["name"])
        reel = copy.deepcopy(attendu)
        regle(reel, "pull_request")["required_approving_review_count"] = 0
        regle(reel, "pull_request")["allowed_merge_methods"] = ["merge", "squash"]
        reel["bypass_actors"] = [{"actor_type": "RepositoryRole", "actor_id": 5, "bypass_mode": "always"}]
        reel["rules"] = [r for r in reel["rules"] if r["type"] != "non_fast_forward"]
        texte = "\n".join(rg.ecarts(attendu, reel))
        self.assertIn("relectures approuvées : attendu 1, trouvé 0", texte)
        self.assertIn("méthodes de fusion : manquant [], en trop ['squash']", texte)
        self.assertIn("contournements", texte)
        self.assertIn("règle non_fast_forward absente", texte)
        self.assertEqual(rg.ecarts(attendu, FauxGitHub.vue(attendu)), [])

    def test_depot_lu_dans_origin_sans_afficher_l_url(self):
        jeton = "ghs_exemple_de_jeton_jamais_affiche"
        for url, attendu in (("https://github.com/o/r.git", "o/r"), ("git@github.com:o/r.git", "o/r"),
                             (f"https://x-access-token:{jeton}@github.com/o/r", "o/r"),
                             ("https://github.com/o/r/", "o/r")):
            with self.subTest(url=url.replace(jeton, "***")):
                res = subprocess.CompletedProcess([], 0, stdout=url + "\n", stderr="")
                with mock.patch.object(rg.subprocess, "run", return_value=res):
                    self.assertEqual(rg.depot_origin(), attendu)
        res = subprocess.CompletedProcess([], 0, stdout=f"https://{jeton}@exemple.test/o/r.git\n", stderr="")
        with mock.patch.object(rg.subprocess, "run", return_value=res):
            code, sortie, erreurs = executer(["verifier"], FauxGitHub())
        self.assertEqual(code, 2)
        self.assertIn("préciser --depot", erreurs)
        self.assertNotIn(jeton, sortie + erreurs)

    def test_depot_invalide_refuse(self):
        code, _, erreurs = executer(["verifier", "--depot", "o/r/../x"], FauxGitHub())
        self.assertEqual(code, 2)
        self.assertIn("propriétaire/dépôt", erreurs)

    def test_json_invalide_refuse(self):
        with tempfile.TemporaryDirectory() as d:
            (Path(d) / "a.json").write_text("{", encoding="utf-8")
            code, _, erreurs = executer(["verifier", "--depot", "o/r", "--dossier", d], FauxGitHub())
        self.assertEqual(code, 2)
        self.assertIn("a.json : JSON invalide", erreurs)


@unittest.skipIf(os.name == "nt", "faux exécutable gh en shell")
class AppelsGh(unittest.TestCase):
    """La vraie classe Gh contre un faux « gh » : ligne de commande, corps sur l'entrée standard, erreurs."""

    def setUp(self):
        self.dossier = tempfile.TemporaryDirectory()
        self.addCleanup(self.dossier.cleanup)
        d = Path(self.dossier.name)
        self.trace = d / "trace"
        faux = d / "gh"
        faux.write_text(
            "#!/bin/sh\n"
            f"printf '%s\\n' \"$@\" > '{self.trace}.args'\n"
            f"cat > '{self.trace}.stdin'\n"
            "case \"$*\" in\n"
            "  *rulesets/404*) echo 'gh: Not Found (HTTP 404)' >&2; exit 1;;\n"
            "esac\n"
            "echo '{\"id\": 12, \"name\": \"x\"}'\n", encoding="utf-8")
        faux.chmod(faux.stat().st_mode | stat.S_IXUSR)
        chemin = os.environ.get("PATH", "")
        patcher = mock.patch.dict(os.environ, {"PATH": f"{d}{os.pathsep}{chemin}"})
        patcher.start()
        self.addCleanup(patcher.stop)

    def test_corps_envoye_sur_l_entree_standard(self):
        corps = {"name": "S55 - essai", "enforcement": "active"}
        self.assertEqual(rg.Gh().api("POST", "repos/o/r/rulesets", corps), {"id": 12, "name": "x"})
        args = Path(f"{self.trace}.args").read_text(encoding="utf-8").splitlines()
        self.assertEqual(args[:3], ["api", "-X", "POST"])
        self.assertIn("X-GitHub-Api-Version: 2022-11-28", args)
        self.assertEqual(args[-3:], ["repos/o/r/rulesets", "--input", "-"])
        self.assertEqual(json.loads(Path(f"{self.trace}.stdin").read_text(encoding="utf-8")), corps)

    def test_get_sans_corps(self):
        rg.Gh().api("GET", "repos/o/r/rulesets/12")
        args = Path(f"{self.trace}.args").read_text(encoding="utf-8").splitlines()
        self.assertNotIn("--input", args)
        self.assertEqual(Path(f"{self.trace}.stdin").read_text(encoding="utf-8"), "")

    def test_erreur_http_avec_indice(self):
        with self.assertRaises(rg.Erreur) as e:
            rg.Gh().api("GET", "repos/o/r/rulesets/404")
        self.assertIn("HTTP 404", str(e.exception))
        self.assertIn("droits administrateur", str(e.exception))

    def test_gh_absent(self):
        with mock.patch.object(rg.subprocess, "run", side_effect=FileNotFoundError("gh")), \
                self.assertRaises(rg.Erreur) as e:
            rg.Gh().api("GET", "repos/o/r/rulesets")
        self.assertIn("cli.github.com", str(e.exception))


if __name__ == "__main__":
    unittest.main()
