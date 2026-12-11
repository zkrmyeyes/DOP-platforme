"""Tests de la documentation (S76, DODP-90), bibliothèque standard seulement.

    python3 -m unittest discover -s scripts/tests -v

- Liens relatifs des fichiers Markdown : chaque fichier visé existe, et chaque ancre (#titre) correspond à un titre du
  document visé, calculée comme GitHub.
- Chemins cités entre accents graves (`scripts/...`, `docs/...`, `infra/...`) : chaque fichier existe, sauf ceux créés
  à l'exécution (autorité de test copiée par scripts/tls-ca.sh).
- docs/architecture.md présente chaque service de docker-compose.yml ; le guide de déploiement et le README ne citent
  que des scripts et des services qui existent, et le README renvoie au guide et à l'architecture.
"""
from __future__ import annotations

import re
import unittest
from collections import Counter
from pathlib import Path

RACINE = Path(__file__).resolve().parents[2]
IGNORES = {".git", "node_modules", "target", ".venv", "dist", "__pycache__"}
GENERES = {"infra/tls/ca.crt"}   # copié depuis la plateforme démarrée, ignoré par git
GUIDE = RACINE / "docs" / "guide-deploiement.md"
ARCHITECTURE = RACINE / "docs" / "architecture.md"

LIEN = re.compile(r"\[[^\]]*\]\(([^)\s]+)(?:\s+\"[^\"]*\")?\)")
CHEMIN_CITE = re.compile(r"`((?:docs|scripts|infra|config-repo|\.github|frontend|scoring-service)/[^`\s*<>{}$]+)`")
SCRIPT_LANCE = re.compile(r"(?:^|[\s(])(?:\./)?(scripts/[\w.-]+\.(?:py|sh))")
LOGS_SERVICE = re.compile(r"docker compose logs(?: -[-\w]+(?: \d+)?)* ([a-z][a-z0-9-]+)")


def fichiers_markdown() -> list[Path]:
    return sorted(p for p in RACINE.rglob("*.md") if not IGNORES & set(p.relative_to(RACINE).parts))


def sans_blocs_de_code(texte: str) -> str:
    return re.sub(r"^```.*?^```", "", texte, flags=re.DOTALL | re.MULTILINE)


def blocs_de_code(texte: str) -> str:
    return "\n".join(re.findall(r"^```[^\n]*\n(.*?)^```", texte, flags=re.DOTALL | re.MULTILINE))


def ancres(chemin: Path) -> set[str]:
    """Ancres des titres d'un document Markdown, selon l'algorithme de GitHub (doublons suffixés -1, -2...)."""
    vues: Counter[str] = Counter()
    resultat = set()
    for ligne in sans_blocs_de_code(chemin.read_text(encoding="utf-8")).splitlines():
        m = re.match(r"^#{1,6}\s+(.*?)\s*#*\s*$", ligne)
        if not m:
            continue
        titre = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", m.group(1))   # lien : son texte seulement
        base = re.sub(r"[^\w\- ]", "", titre.lower()).replace(" ", "-")
        resultat.add(base if not vues[base] else f"{base}-{vues[base]}")
        vues[base] += 1
    return resultat


def services_compose() -> list[str]:
    services, dedans = [], False
    for ligne in (RACINE / "docker-compose.yml").read_text(encoding="utf-8").splitlines():
        if re.match(r"^\S", ligne):
            dedans = ligne.startswith("services:")
            continue
        m = re.match(r"^  ([a-z][a-z0-9-]*):\s*$", ligne)
        if dedans and m:
            services.append(m.group(1))
    return services


class Liens(unittest.TestCase):
    def test_liens_relatifs_et_ancres(self):
        casses = []
        for doc in fichiers_markdown():
            for m in LIEN.finditer(sans_blocs_de_code(doc.read_text(encoding="utf-8"))):
                cible = m.group(1)
                if re.match(r"^[a-z][a-z0-9+.-]*:", cible):   # https:, mailto:...
                    continue
                chemin, _, ancre = cible.partition("#")
                vise = (doc.parent / chemin).resolve() if chemin else doc
                if not vise.exists():
                    casses.append(f"{doc.relative_to(RACINE)} : {cible} (fichier absent)")
                elif ancre and vise.suffix == ".md" and ancre not in ancres(vise):
                    casses.append(f"{doc.relative_to(RACINE)} : {cible} (titre absent)")
        self.assertEqual(casses, [], "liens cassés :\n" + "\n".join(casses))

    def test_chemins_cites_existent(self):
        absents = []
        for doc in fichiers_markdown():
            for m in CHEMIN_CITE.finditer(doc.read_text(encoding="utf-8")):
                chemin = m.group(1).rstrip(".,;:)")
                if chemin in GENERES or (RACINE / chemin).exists() or (doc.parent / chemin).exists():
                    continue
                absents.append(f"{doc.relative_to(RACINE)} : {chemin}")
        self.assertEqual(absents, [], "chemins cités introuvables :\n" + "\n".join(absents))

    def test_calcul_des_ancres_comme_github(self):
        self.assertIn("2-créer-le-fichier-env", ancres(GUIDE))
        self.assertIn("8-exploiter--arrêter-mettre-à-jour-réinitialiser", ancres(GUIDE))
        self.assertIn("4-faire-confiance-à-lautorité-de-test", ancres(GUIDE))


class GuideEtArchitecture(unittest.TestCase):
    def test_l_architecture_presente_chaque_service(self):
        texte = ARCHITECTURE.read_text(encoding="utf-8")
        services = services_compose()
        self.assertGreaterEqual(len(services), 18)
        absents = [s for s in services if f"`{s}`" not in texte]
        self.assertEqual(absents, [], "services de docker-compose.yml absents de docs/architecture.md")

    def test_le_guide_et_le_readme_lancent_des_scripts_qui_existent(self):
        for doc in (GUIDE, RACINE / "README.md"):
            scripts = set(SCRIPT_LANCE.findall(blocs_de_code(doc.read_text(encoding="utf-8"))))
            with self.subTest(doc=doc.name):
                self.assertTrue(scripts, "aucun script cité")
                self.assertEqual({s for s in scripts if not (RACINE / s).is_file()}, set())

    def test_le_guide_cite_des_services_qui_existent(self):
        cites = set(LOGS_SERVICE.findall(GUIDE.read_text(encoding="utf-8")))
        self.assertTrue(cites)
        self.assertLessEqual(cites, set(services_compose()))

    def test_le_guide_suit_les_etapes_de_la_dast(self):
        """Le guide et la DAST font la même chose : si l'une change, l'autre doit suivre."""
        guide = GUIDE.read_text(encoding="utf-8")
        dast = (RACINE / ".github" / "workflows" / "dast.yml").read_text(encoding="utf-8")
        for commande in ("python3 scripts/generer-env.py", "docker compose up -d --build --wait", "scripts/tls-ca.sh",
                         "scripts/smoke-test.sh", "scripts/donnees-synthetiques.py"):
            with self.subTest(commande=commande):
                self.assertIn(commande, guide)
                self.assertIn(commande, dast)

    def test_le_readme_renvoie_au_guide_et_a_l_architecture(self):
        readme = (RACINE / "README.md").read_text(encoding="utf-8")
        for lien in ("(docs/guide-deploiement.md)", "(docs/architecture.md)", "(docs/uml/README.md)"):
            self.assertIn(lien, readme)

    def test_la_grille_de_validation_couvre_chaque_etape(self):
        guide = GUIDE.read_text(encoding="utf-8")
        grille = guide[guide.index("## 10. Validation du guide"):]
        for etape in range(9):
            self.assertRegex(grille, rf"\n\| {etape}\. ", f"étape {etape} absente de la grille de validation")


if __name__ == "__main__":
    unittest.main()
