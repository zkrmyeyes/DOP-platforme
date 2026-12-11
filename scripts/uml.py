#!/usr/bin/env python3
"""S75 (DODP-89) - Dossier de conception UML : génération des images et vérification des diagrammes.

Les diagrammes sont écrits en PlantUML dans docs/uml/*.puml ; leurs images SVG (docs/uml/svg/) sont versionnées pour
être lues sur GitHub et reprises dans le rapport.

  python3 scripts/uml.py generer [--png DOSSIER]   # SVG (et PNG en option) ; Java 17+ et accès à Maven Central
  python3 scripts/uml.py verifier                  # sans Java : images à jour, diagrammes conformes au code

`generer` télécharge PlantUML (édition MIT, version figée) depuis Maven Central dans ~/.cache/dop-uml et vérifie son
empreinte SHA-256 avant de l'exécuter. `verifier` est aussi exécuté par la CI (scripts/tests/test_uml.py) :
  - chaque .puml a son SVG, généré depuis exactement ce source (source embarqué dans le SVG), sans erreur ;
  - les acteurs des cas d'utilisation sont exactement les rôles de l'application (enum Role d'auth-service) ;
  - chaque classe, attribut, méthode et valeur d'énumération des diagrammes de classes existe dans le code ;
  - chaque appel HTTP des diagrammes de séquence correspond à un point d'entrée réel.
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zlib
from pathlib import Path

RACINE = Path(__file__).resolve().parents[1]
DOSSIER_UML = RACINE / "docs" / "uml"
DOSSIER_SVG = DOSSIER_UML / "svg"

PLANTUML_VERSION = "1.2026.10"
PLANTUML_SHA256 = "b0387a5d8edf062a288017fa1b52aa1774ae6f7e90705194eaecff5ab8b80662"
PLANTUML_URL = ("https://repo1.maven.org/maven2/net/sourceforge/plantuml/plantuml-mit/"
                f"{PLANTUML_VERSION}/plantuml-mit-{PLANTUML_VERSION}.jar")

# Paquet PlantUML -> code source qu'il décrit
SOURCES = {
    "auth-service": RACINE / "auth-service" / "src" / "main" / "java",
    "assujettis-service": RACINE / "assujettis-service" / "src" / "main" / "java",
    "declaration-service": RACINE / "declaration-service" / "src" / "main" / "java",
    "workflow-service": RACINE / "workflow-service" / "src" / "main" / "java",
    "reconciliation-service": RACINE / "reconciliation-service" / "src" / "main" / "java",
    "scoring-service (Python)": RACINE / "scoring-service" / "app",
}
ROLES = RACINE / "auth-service" / "src" / "main" / "java" / "ma" / "ensa" / "dop" / "auth" / "Role.java"
# Préfixes de la gateway retirés avant le service (StripPrefix) : /workflow/dossiers -> workflow-service /dossiers
PREFIXES_GATEWAY = ("/workflow", "/document", "/notification", "/audit", "/scoring")

_ALPHABET_PLANTUML = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz-_"
_ALPHABET_BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"


class ErreurUml(Exception):
    pass


# --- Images ---------------------------------------------------------------------------------------------------------

def _relatif(chemin: Path) -> str:
    try:
        return str(chemin.relative_to(RACINE))
    except ValueError:
        return str(chemin)


def diagrammes() -> list[Path]:
    return sorted(DOSSIER_UML.glob("*.puml"))


def corps(source: str) -> str:
    """Texte entre la ligne @startuml et la ligne @enduml, tel que PlantUML l'embarque dans l'image."""
    lignes = source.replace("\r\n", "\n").split("\n")
    debut = next(i for i, ligne in enumerate(lignes) if ligne.strip().startswith("@startuml"))
    fin = next(i for i, ligne in enumerate(lignes) if ligne.strip().startswith("@enduml"))
    return "\n".join(lignes[debut + 1:fin]).strip()


def source_embarque(svg: str) -> str:
    """Décode le source PlantUML embarqué dans un SVG (<?plantuml-src ...?> : deflate, base64 à l'alphabet PlantUML)."""
    trouve = re.search(r"<\?plantuml-src (\S+)\?>", svg)
    if not trouve:
        raise ErreurUml("aucun source PlantUML embarqué")
    texte = trouve.group(1).translate(str.maketrans(_ALPHABET_PLANTUML, _ALPHABET_BASE64))
    texte += "=" * (-len(texte) % 4)
    return zlib.decompress(base64.b64decode(texte), -15).decode("utf-8").replace("\r\n", "\n").strip()


def verifier_images() -> list[str]:
    erreurs = []
    attendus = {p.stem for p in diagrammes()}
    for puml in diagrammes():
        svg = DOSSIER_SVG / f"{puml.stem}.svg"
        if not svg.exists():
            erreurs.append(f"{_relatif(svg)} manquant : python3 scripts/uml.py generer")
            continue
        contenu = svg.read_text(encoding="utf-8")
        if "Syntax Error" in contenu:
            erreurs.append(f"{_relatif(svg)} : erreur de syntaxe dans {puml.name}")
        try:
            if source_embarque(contenu) != corps(puml.read_text(encoding="utf-8")):
                erreurs.append(f"{_relatif(svg)} n'est plus à jour : python3 scripts/uml.py generer")
        except ErreurUml as e:
            erreurs.append(f"{_relatif(svg)} : {e}")
    for svg in sorted(DOSSIER_SVG.glob("*.svg")):
        if svg.stem not in attendus:
            erreurs.append(f"{_relatif(svg)} ne correspond à aucun .puml : à supprimer")
    return erreurs


def jar_plantuml(cache: Path) -> Path:
    jar = cache / f"plantuml-mit-{PLANTUML_VERSION}.jar"
    if not jar.exists():
        cache.mkdir(parents=True, exist_ok=True)
        print(f"Téléchargement de PlantUML {PLANTUML_VERSION} (Maven Central)...")
        with urllib.request.urlopen(PLANTUML_URL, timeout=120) as reponse, tempfile.NamedTemporaryFile(
                dir=cache, delete=False) as tmp:
            shutil.copyfileobj(reponse, tmp)
        Path(tmp.name).replace(jar)
    empreinte = hashlib.sha256(jar.read_bytes()).hexdigest()
    if empreinte != PLANTUML_SHA256:
        jar.unlink()
        raise ErreurUml(f"empreinte SHA-256 inattendue pour {jar.name} ({empreinte}) : fichier supprimé, rien exécuté")
    return jar


def generer(png: Path | None) -> None:
    java = shutil.which("java")
    if not java:
        raise ErreurUml("Java 17 ou plus est nécessaire pour générer les images (PlantUML)")
    cache = Path(os.environ.get("XDG_CACHE_HOME", Path.home() / ".cache")) / "dop-uml"
    jar = jar_plantuml(cache)
    sources = [str(p) for p in diagrammes()]
    formats = [("-tsvg", DOSSIER_SVG)] + ([("-tpng", png)] if png else [])
    for option, sortie in formats:
        sortie.mkdir(parents=True, exist_ok=True)
        commande = [java, "-Djava.awt.headless=true", "-jar", str(jar), option, "-charset", "UTF-8",
                    "-o", str(sortie.resolve()), *sources]
        if subprocess.run(commande, check=False).returncode != 0:
            raise ErreurUml("PlantUML a signalé une erreur (voir ci-dessus)")
    print(f"{len(sources)} diagrammes générés dans {_relatif(DOSSIER_SVG)}" + (f" et {png}" if png else ""))


# --- Diagrammes de cas d'utilisation ----------------------------------------------------------------------------------

def roles_application() -> set[str]:
    texte = ROLES.read_text(encoding="utf-8")
    return set(re.findall(r"\b[A-Z][A-Z_]+\b", re.search(r"enum Role\s*\{([^}]*)\}", texte).group(1)))


def acteurs(source: str) -> set[str]:
    return set(re.findall(r'^\s*actor\s+(?:"[^"]*"|\S+)\s+as\s+(\w+)', source, re.MULTILINE))


def verifier_acteurs() -> list[str]:
    """Chaque rôle de l'application est un acteur (alias identique) d'au moins un diagramme de cas d'utilisation."""
    vus: set[str] = set()
    for puml in diagrammes():
        if "cas-utilisation" in puml.stem:
            vus |= acteurs(puml.read_text(encoding="utf-8"))
    manquants = roles_application() - vus
    return [f"rôles sans acteur dans les cas d'utilisation : {sorted(manquants)}"] if manquants else []


# --- Diagrammes de classes -----------------------------------------------------------------------------------------

_TYPE = re.compile(r'^\s*(?:abstract\s+class|class|interface|enum|record)\s+(?:"([^"]+)"\s+as\s+\w+|(\w+))'
                   r'(?:<[^>]*>)?[^{]*\{\s*$')
_TYPE_SANS_CORPS = re.compile(r'^\s*(?:abstract\s+class|class|interface|enum|record)\s+(\w+)\b[^{]*$')


def types_decrits(source: str) -> list[tuple[str, str, str, list[str]]]:
    """(paquet, genre, nom, lignes du corps) de chaque type décrit avec un corps dans un paquet."""
    resultat, paquet, courant = [], None, None
    for ligne in source.split("\n"):
        brute = ligne.strip()
        if courant is not None:
            if brute == "}":
                resultat.append(courant)
                courant = None
            elif brute:
                courant[3].append(brute)
            continue
        m_paquet = re.match(r'^package\s+"([^"]+)"', brute)
        if m_paquet:
            paquet = m_paquet.group(1)
            continue
        if brute == "}":
            paquet = None
            continue
        genre = "class" if brute.startswith("abstract") else (brute.split() or [""])[0]
        m_type = _TYPE.match(ligne)
        if m_type and paquet:
            courant = (paquet, genre, m_type.group(1) or m_type.group(2), [])
            continue
        m_sans_corps = _TYPE_SANS_CORPS.match(ligne)
        if m_sans_corps and paquet:
            resultat.append((paquet, genre, m_sans_corps.group(1), []))
    return resultat


def _fichiers(paquet: str) -> list[Path]:
    racine = SOURCES[paquet]
    return sorted(racine.rglob("*.py" if paquet.endswith("(Python)") else "*.java"))


def _definition_java(nom: str, fichiers: list[Path]) -> str | None:
    """Source du type : son fichier (Nom.java) d'abord, sinon un fichier qui le déclare (type imbriqué)."""
    motif = re.compile(rf"\b(?:class|interface|enum|record)\s+{nom}\b")
    for f in sorted(fichiers, key=lambda f: f.stem != nom):
        texte = f.read_text(encoding="utf-8")
        if motif.search(texte):
            return texte
    return None


def _definition_python(nom: str, genre_stereotype: str, fichiers: list[Path]) -> str | None:
    for f in fichiers:
        texte = f.read_text(encoding="utf-8")
        if f.stem == nom and "module" in genre_stereotype:
            return texte
        bloc = re.search(rf"^class {nom}\b.*?(?=^\S|\Z)", texte, re.MULTILINE | re.DOTALL)
        if bloc:
            return bloc.group(0)
    return None


def _membre(ligne: str) -> tuple[str, str] | None:
    """('attribut' | 'methode' | 'valeur', nom) d'une ligne du corps d'un type."""
    ligne = re.sub(r"^\{(static|abstract)\}\s*", "", ligne.lstrip("-+#~ ").strip())
    ligne = re.sub(r"^\{(static|abstract)\}\s*", "", ligne)
    m = re.match(r"(\w+)\s*\(", ligne)
    if m:
        return "methode", m.group(1)
    m = re.match(r"(\w+)\s*:", ligne)
    if m:
        return "attribut", m.group(1)
    if re.fullmatch(r"[A-Z][A-Z0-9_]*", ligne):
        return "valeur", ligne
    return None


def verifier_classes() -> list[str]:
    erreurs = []
    for puml in diagrammes():
        source = puml.read_text(encoding="utf-8")
        for paquet, genre, nom, lignes in types_decrits(source):
            if paquet not in SOURCES:
                erreurs.append(f"{puml.name} : paquet « {paquet} » inconnu de scripts/uml.py")
                continue
            python = paquet.endswith("(Python)")
            entete = next((l for l in source.split("\n") if re.search(rf'\b{nom}\b[^{{]*\{{\s*$', l)), "")
            texte = (_definition_python(nom, entete, _fichiers(paquet)) if python
                     else _definition_java(nom, _fichiers(paquet)))
            if texte is None:
                erreurs.append(f"{puml.name} : {genre} {nom} introuvable dans {paquet}")
                continue
            for ligne in lignes:
                membre = _membre(ligne)
                if membre is None:
                    continue
                sorte, valeur = membre
                if sorte == "methode":
                    present = re.search(rf"\b(?:def\s+)?{valeur}\s*\(", texte)
                elif sorte == "attribut":
                    present = re.search(rf"(?:\b[\w<>, ?\[\]]+\s+{valeur}\s*[;=,)]|\b{valeur}\s*:|self\.{valeur}\b)",
                                        texte)
                else:
                    present = re.search(rf"\b{valeur}\b", texte)
                if not present:
                    erreurs.append(f"{puml.name} : {nom}.{valeur} ({sorte}) introuvable dans {paquet}")
    return erreurs


# --- Diagrammes de séquence ----------------------------------------------------------------------------------------

def _normaliser(chemin: str) -> str:
    chemin = chemin.split("?")[0].rstrip("/") or "/"
    return re.sub(r"\{[^}]*\}", "{}", chemin)


def points_d_entree() -> set[str]:
    """« MÉTHODE /chemin » de tous les contrôleurs Spring du dépôt et des routes FastAPI de scoring-service."""
    resultat: set[str] = set()
    for f in sorted(RACINE.glob("*/src/main/java/**/*Controller.java")):
        texte = f.read_text(encoding="utf-8")
        declaration = re.search(r"\bclass\s+\w+", texte)
        entete = texte[:declaration.start()] if declaration else ""
        chemins_classe = re.findall(r'@RequestMapping\(\s*(?:(?:value|path)\s*=\s*)?"([^"]*)"', entete)
        base = chemins_classe[-1] if chemins_classe else ""
        texte = texte[declaration.start():] if declaration else texte
        for verbe, arguments in re.findall(r"@(Get|Post|Put|Patch|Delete)Mapping(?:\(([^)]*)\))?", texte):
            arguments = arguments or ""
            chaine = None
            if not re.match(r"\s*(consumes|produces|params|headers)\s*=", arguments):
                chaine = re.search(r'"([^"]*)"', arguments)
            elif re.search(r"\b(value|path)\s*=", arguments):
                chaine = re.search(r'(?:value|path)\s*=\s*"([^"]*)"', arguments)
            resultat.add(f"{verbe.upper()} {_normaliser(base + (chaine.group(1) if chaine else ''))}")
    scoring = RACINE / "scoring-service" / "app" / "main.py"
    for verbe, chemin in re.findall(r'@app\.(get|post|put|patch|delete)\("([^"]+)"', scoring.read_text(encoding="utf-8")):
        resultat.add(f"{verbe.upper()} {_normaliser(chemin)}")
    return resultat


def appels(source: str) -> list[str]:
    return [f"{m} {c}" for m, c in re.findall(r"\b(GET|POST|PUT|PATCH|DELETE) (/[\w/{}.?=&-]*)", source)]


def verifier_sequences() -> list[str]:
    connus = points_d_entree()
    erreurs = []
    for puml in diagrammes():
        if "sequence" not in puml.stem:
            continue
        for appel in appels(puml.read_text(encoding="utf-8")):
            verbe, chemin = appel.split(" ", 1)
            candidats = [_normaliser(chemin)]
            candidats += [_normaliser(chemin[len(p):]) for p in PREFIXES_GATEWAY if chemin.startswith(p + "/")]
            if not any(f"{verbe} {c}" in connus for c in candidats):
                erreurs.append(f"{puml.name} : {appel} ne correspond à aucun point d'entrée du code")
    return erreurs


def verifier() -> list[str]:
    return verifier_images() + verifier_acteurs() + verifier_classes() + verifier_sequences()


def main(arguments: list[str] | None = None) -> int:
    parseur = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sous = parseur.add_subparsers(dest="commande", required=True)
    gen = sous.add_parser("generer", help="génère les SVG de docs/uml/svg (Java et Maven Central nécessaires)")
    gen.add_argument("--png", type=Path, help="génère aussi des PNG dans ce dossier (rapport, diaporama)")
    sous.add_parser("verifier", help="vérifie images et diagrammes, sans Java")
    options = parseur.parse_args(arguments)
    try:
        if options.commande == "generer":
            generer(options.png)
        erreurs = verifier()
    except ErreurUml as e:
        print(f"ERREUR : {e}", file=sys.stderr)
        return 1
    for erreur in erreurs:
        print(f"ERREUR : {erreur}", file=sys.stderr)
    if not erreurs:
        print(f"OK : {len(diagrammes())} diagrammes à jour et conformes au code")
    return 1 if erreurs else 0


if __name__ == "__main__":
    sys.exit(main())
