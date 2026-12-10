#!/usr/bin/env python3
"""S55 - Règles de branche GitHub (rulesets) de la plateforme DOP, versionnées dans .github/rulesets/.

- main : pull request obligatoire, au moins 1 relecture approuvée, toutes les vérifications de la CI vertes,
  discussions résolues, ni suppression ni force-push, aucun contournement (administrateurs compris) ;
- develop : pull request obligatoire et toutes les vérifications vertes, sans relecture imposée.

Usage (depuis la racine du dépôt, GitHub CLI connecté avec les droits administrateur du dépôt) :
    python3 scripts/regles-github.py verifier                  # lecture seule : écarts entre GitHub et les fichiers
    python3 scripts/regles-github.py appliquer --simulation    # ce qui serait créé ou mis à jour, sans rien envoyer
    python3 scripts/regles-github.py appliquer                 # crée ou met à jour les rulesets, puis vérifie

Les rulesets sont retrouvés par leur nom : une nouvelle exécution met à jour au lieu de dupliquer, et les autres
rulesets du dépôt ne sont jamais modifiés. Tout passe par « gh api » : le script ne lit, ne demande ni n'affiche
aucun jeton. Seule bibliothèque utilisée : celle de Python (3.10 ou plus).
"""
from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

RACINE = Path(__file__).resolve().parent.parent
DOSSIER_REGLES = RACINE / ".github" / "rulesets"
ENTETES = ["-H", "Accept: application/vnd.github+json", "-H", "X-GitHub-Api-Version: 2022-11-28"]
METHODES_PAR_DEFAUT = ["merge", "rebase", "squash"]


class Erreur(Exception):
    """Erreur à afficher telle quelle (sans trace)."""


class Gh:
    """Appels à l'API REST de GitHub par GitHub CLI, qui gère l'authentification."""

    def api(self, methode: str, chemin: str, corps: dict | None = None):
        commande = ["gh", "api", "-X", methode, *ENTETES, chemin]
        if corps is not None:
            commande += ["--input", "-"]
        try:
            # entrée standard toujours fournie (vide sans corps) : jamais d'attente sur celle du terminal
            res = subprocess.run(commande, input="" if corps is None else json.dumps(corps),
                                 capture_output=True, text=True, encoding="utf-8", check=False)
        except FileNotFoundError:
            raise Erreur("GitHub CLI (gh) introuvable : l'installer (https://cli.github.com) puis « gh auth login »")
        if res.returncode != 0:
            message = (res.stderr or res.stdout).strip().splitlines()
            detail = message[-1] if message else f"code {res.returncode}"
            indice = ""
            if "403" in detail or "404" in detail:
                indice = " (droits administrateur du dépôt requis : « gh auth status » pour le compte utilisé)"
            raise Erreur(f"{methode} {chemin} : {detail}{indice}")
        return json.loads(res.stdout) if res.stdout.strip() else None


def depot_origin() -> str:
    """propriétaire/dépôt lu dans l'URL du remote origin (jamais affichée : elle peut contenir un jeton)."""
    try:
        url = subprocess.run(["git", "-C", str(RACINE), "remote", "get-url", "origin"], capture_output=True,
                             text=True, check=True).stdout.strip()
    except (OSError, subprocess.CalledProcessError):
        url = ""
    m = re.search(r"github\.com[:/]+([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+?)(?:\.git)?/*$", url)
    if not m:
        raise Erreur("dépôt GitHub introuvable dans le remote origin : préciser --depot propriétaire/dépôt")
    return f"{m.group(1)}/{m.group(2)}"


def charger(dossier: Path) -> list[dict]:
    fichiers = sorted(dossier.glob("*.json"))
    if not fichiers:
        raise Erreur(f"aucun ruleset dans {dossier}")
    regles = []
    for f in fichiers:
        try:
            r = json.loads(f.read_text(encoding="utf-8"))
        except json.JSONDecodeError as e:
            raise Erreur(f"{f.name} : JSON invalide ({e})")
        if not r.get("name"):
            raise Erreur(f"{f.name} : champ « name » absent")
        regles.append(r)
    noms = [r["name"] for r in regles]
    if len(set(noms)) != len(noms):
        raise Erreur("deux fichiers de .github/rulesets portent le même nom de ruleset")
    return regles


def resume(r: dict) -> dict:
    """Forme comparable d'un ruleset : celle des fichiers et celle que renvoie GitHub (champs en plus ignorés)."""
    ref = (r.get("conditions") or {}).get("ref_name") or {}
    regles: dict[str, dict] = {}
    for regle in r.get("rules") or []:
        p = regle.get("parameters") or {}
        if regle.get("type") == "pull_request":
            regles["pull_request"] = {
                "relectures approuvées": p.get("required_approving_review_count", 0),
                "relectures retirées à chaque push": bool(p.get("dismiss_stale_reviews_on_push")),
                "relecture des propriétaires du code": bool(p.get("require_code_owner_review")),
                "approbation du dernier push": bool(p.get("require_last_push_approval")),
                "discussions résolues": bool(p.get("required_review_thread_resolution")),
                "méthodes de fusion": sorted(p.get("allowed_merge_methods") or METHODES_PAR_DEFAUT),
            }
        elif regle.get("type") == "required_status_checks":
            regles["required_status_checks"] = {
                "branche à jour": bool(p.get("strict_required_status_checks_policy")),
                "vérifications": sorted(f"{c.get('context')} [app {c.get('integration_id', 'toutes')}]"
                                        for c in p.get("required_status_checks") or []),
            }
        else:
            regles[regle.get("type")] = {}
    return {
        "cible": r.get("target", "branch"),
        "application": r.get("enforcement"),
        "branches": sorted(ref.get("include") or []),
        "exclusions": sorted(ref.get("exclude") or []),
        "contournements": sorted(f"{b.get('actor_type')} {b.get('actor_id')} ({b.get('bypass_mode', 'always')})"
                                 for b in r.get("bypass_actors") or []),
        "regles": regles,
    }


def ecarts(attendu: dict, reel: dict) -> list[str]:
    a, b = resume(attendu), resume(reel)
    sortie = [f"{cle} : attendu {a[cle]}, trouvé {b[cle]}" for cle in a if cle != "regles" and a[cle] != b[cle]]
    for type_ in sorted(set(a["regles"]) | set(b["regles"])):
        if type_ not in b["regles"]:
            sortie.append(f"règle {type_} absente")
        elif type_ not in a["regles"]:
            sortie.append(f"règle {type_} en trop")
        else:
            pa, pb = a["regles"][type_], b["regles"][type_]
            for cle in pa:
                if pa[cle] == pb.get(cle):
                    continue
                if isinstance(pa[cle], list) and isinstance(pb.get(cle), list):
                    manque = [x for x in pa[cle] if x not in pb[cle]]
                    trop = [x for x in pb[cle] if x not in pa[cle]]
                    sortie.append(f"{type_}, {cle} : manquant {manque}, en trop {trop}")
                else:
                    sortie.append(f"{type_}, {cle} : attendu {pa[cle]}, trouvé {pb.get(cle)}")
    return sortie


def existants(gh, depot: str) -> dict[str, dict]:
    """Rulesets du dépôt, par nom (la liste ne contient pas le détail des règles)."""
    liste = gh.api("GET", f"repos/{depot}/rulesets?per_page=100&includes_parents=false") or []
    return {r["name"]: r for r in liste}


def description(r: dict) -> str:
    s = resume(r)
    pr = s["regles"].get("pull_request")
    checks = s["regles"].get("required_status_checks", {}).get("vérifications", [])
    morceaux = [", ".join(s["branches"]) or "aucune branche"]
    morceaux.append(f"PR + {pr['relectures approuvées']} relecture(s)" if pr else "PR non exigée")
    morceaux.append(f"{len(checks)} vérification(s) requise(s)")
    return " ; ".join(morceaux)


def verifier(gh, depot: str, regles: list[dict]) -> int:
    presents = existants(gh, depot)
    code = 0
    for attendu in regles:
        nom = attendu["name"]
        if nom not in presents:
            print(f"ABSENT {nom} : lancer « python3 scripts/regles-github.py appliquer »")
            code = 1
            continue
        reel = gh.api("GET", f"repos/{depot}/rulesets/{presents[nom]['id']}")
        liste = ecarts(attendu, reel)
        if liste:
            code = 1
            print(f"ÉCART  {nom} (id {presents[nom]['id']})")
            for e in liste:
                print(f"       - {e}")
        else:
            print(f"OK     {nom} (id {presents[nom]['id']}) : {description(attendu)}")
    autres = sorted(f"{n} ({r.get('enforcement')})" for n, r in presents.items()
                    if n not in {a["name"] for a in regles})
    if autres:
        print(f"Autres rulesets du dépôt, non gérés par ce script : {', '.join(autres)}")
    return code


def appliquer(gh, depot: str, regles: list[dict], simulation: bool) -> int:
    presents = existants(gh, depot)
    for r in regles:
        nom = r["name"]
        if nom in presents:
            id_ = presents[nom]["id"]
            if simulation:
                print(f"[simulation] mise à jour de « {nom} » (id {id_}) : {description(r)}")
                continue
            gh.api("PUT", f"repos/{depot}/rulesets/{id_}", r)
            print(f"mis à jour : {nom} (id {id_})")
        else:
            if simulation:
                print(f"[simulation] création de « {nom} » : {description(r)}")
                continue
            cree = gh.api("POST", f"repos/{depot}/rulesets", r)
            print(f"créé : {nom} (id {cree.get('id') if cree else '?'})")
    if simulation:
        return 0
    print("Vérification")
    return verifier(gh, depot, regles)


def arguments(argv: list[str] | None = None) -> argparse.Namespace:
    p = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    p.add_argument("action", choices=["verifier", "appliquer"])
    p.add_argument("--depot", help="propriétaire/dépôt (par défaut : celui du remote origin)")
    p.add_argument("--simulation", action="store_true", help="avec appliquer : afficher sans rien envoyer")
    p.add_argument("--dossier", type=Path, default=DOSSIER_REGLES, help=argparse.SUPPRESS)
    return p.parse_args(argv)


def main(argv: list[str] | None = None, gh=None) -> int:
    args = arguments(argv)
    try:
        regles = charger(args.dossier)
        depot = args.depot or depot_origin()
        if not re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", depot):
            raise Erreur(f"--depot attendu sous la forme propriétaire/dépôt, reçu « {depot} »")
        gh = gh or Gh()
        print(f"Dépôt {depot}")
        if args.action == "verifier":
            return verifier(gh, depot, regles)
        return appliquer(gh, depot, regles, args.simulation)
    except Erreur as e:
        print(f"ERREUR - {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
