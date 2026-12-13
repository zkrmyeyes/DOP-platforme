#!/usr/bin/env python3
"""S76 - Fichier .env de la plateforme DOP, créé depuis .env.example avec des secrets aléatoires.

Usage (depuis la racine du dépôt ; Python 3.10 ou plus, bibliothèque standard seulement) :
    python3 scripts/generer-env.py               # crée .env (refuse d'écraser un fichier existant)
    python3 scripts/generer-env.py --verifier    # contrôle un .env existant, sans afficher aucune valeur
    python3 scripts/generer-env.py --completer   # ajoute à un .env existant les variables qui lui manquent

Chaque secret est tiré par le module « secrets » de Python, propre à cette installation :
- *_ENCRYPTION_KEY : 32 octets aléatoires en Base64 (clés AES-256) ;
- JWT_SECRET : 32 octets aléatoires en hexadécimal (64 caractères) ;
- *_PASSWORD : 24 octets aléatoires en hexadécimal (48 caractères, utilisables tels quels dans une adresse) ;
- DOP_ADMIN_PASSWORD : 4 groupes de 4 caractères sans caractère ambigu (0, O, 1, l, I, o), séparés par des tirets,
  pour être saisi à la main à la première connexion (environ 92 bits).
Les autres variables reprennent la valeur de .env.example (adresse de l'administrateur, compte RabbitMQ, courriels,
adresse du frontend) ; le certificat des récépissés reste vide (scripts/generer-certificat-recepisse.sh le remplit).

Le fichier est créé avec les droits 600 (lecture et écriture pour son seul propriétaire). Rien n'affiche une valeur :
seulement des noms de variables. Une variable de .env.example que ce script ne connaît pas l'arrête avant toute
écriture : c'est peut-être un secret, à déclarer ici (le test scripts/tests/test_generer_env.py le rappelle).
"""
from __future__ import annotations

import argparse
import base64
import binascii
import os
import re
import secrets
import shutil
import subprocess
import sys
from datetime import date
from pathlib import Path

RACINE = Path(__file__).resolve().parent.parent
MODELE = RACINE / ".env.example"
FICHIER = RACINE / ".env"

# Variables reprises telles quelles de .env.example : ce ne sont pas des secrets.
REPRISES = {
    "DOP_ADMIN_EMAIL": "adresse du compte administrateur initial",
    "RABBITMQ_USER": "nom du compte applicatif RabbitMQ",
    "SMTP_ACTIF": "envoi des courriels, désactivé par défaut",
    "SMTP_HOST": "serveur SMTP de test, vide par défaut",
    "DOP_URL_FRONTEND": "adresse publique du frontend, dans les liens des courriels",
    "RECEPISSE_KEYSTORE_BASE64": "rempli par scripts/generer-certificat-recepisse.sh",
    "RECEPISSE_KEYSTORE_PASSWORD": "rempli par scripts/generer-certificat-recepisse.sh",
}
# Variables qui peuvent rester vides (fonction facultative).
FACULTATIVES = {"SMTP_HOST", "RECEPISSE_KEYSTORE_BASE64", "RECEPISSE_KEYSTORE_PASSWORD"}
# Mots de passe placés dans une adresse (config-repo/application.yml : http://eureka:${EUREKA_PASSWORD}@...).
DANS_UNE_ADRESSE = {"EUREKA_PASSWORD"}
# Bornes imposées par les services (BCrypt ne lit que 72 octets ; compte de service : 16 caractères au moins).
BORNES = {"RECONCILIATION_SERVICE_PASSWORD": (16, 72), "DOP_ADMIN_PASSWORD": (8, 72)}
MOT_DE_PASSE_MIN = 16

ALPHABET_ADMIN = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"
ACTIVE = re.compile(r"^([A-Z][A-Z0-9_]*)=(.*)$")
COMMENTEE = re.compile(r"^#\s*([A-Z][A-Z0-9_]*)=")
SURE_DANS_UNE_ADRESSE = re.compile(r"^[A-Za-z0-9._~-]+$")


class Erreur(Exception):
    """Erreur à afficher telle quelle (sans trace)."""


def nature(nom: str) -> str:
    """Traitement d'une variable de .env.example ; une variable inconnue arrête tout (secret possible)."""
    if nom in REPRISES:
        return "reprise"
    if nom == "JWT_SECRET":
        return "jwt"
    if nom.endswith("_ENCRYPTION_KEY"):
        return "cle"
    if nom == "DOP_ADMIN_PASSWORD":
        return "admin"
    if nom.endswith("_PASSWORD"):
        return "mot-de-passe"
    raise Erreur(f"variable inconnue dans .env.example : {nom}. Déclarez dans scripts/generer-env.py s'il faut la "
                 "générer (secret) ou la reprendre telle quelle (REPRISES) ; rien n'a été écrit.")


def mot_de_passe_admin() -> str:
    while True:
        mdp = "-".join("".join(secrets.choice(ALPHABET_ADMIN) for _ in range(4)) for _ in range(4))
        if any(c.isupper() for c in mdp) and any(c.islower() for c in mdp) and any(c.isdigit() for c in mdp):
            return mdp


def valeur(nom: str, sorte: str, exemple: str) -> str:
    if sorte == "jwt":
        return secrets.token_hex(32)
    if sorte == "cle":
        return base64.b64encode(secrets.token_bytes(32)).decode("ascii")
    if sorte == "admin":
        return mot_de_passe_admin()
    if sorte == "mot-de-passe":
        return secrets.token_hex(24)
    return exemple


def sans_guillemets(brut: str) -> str:
    """Valeur telle que docker compose la lit : guillemets retirés, commentaire de fin de ligne ignoré."""
    v = brut.strip()
    if len(v) >= 2 and v[0] == v[-1] and v[0] in "'\"":
        return v[1:-1]
    return re.split(r"\s+#", v, maxsplit=1)[0].strip()


class Fichier:
    """Lignes d'un fichier .env, ses variables actives et celles laissées en commentaire (facultatives)."""

    def __init__(self, lignes: list[str]) -> None:
        self.lignes = lignes
        self.valeurs: dict[str, str] = {}
        self.commentees: set[str] = set()


def lire(chemin: Path) -> Fichier:
    try:
        texte = chemin.read_text(encoding="utf-8-sig")
    except FileNotFoundError:
        raise Erreur(f"{chemin} introuvable") from None
    f = Fichier(texte.splitlines())
    for ligne in f.lignes:
        m = ACTIVE.match(ligne.strip())
        if m:
            f.valeurs[m.group(1)] = sans_guillemets(m.group(2))
        elif (c := COMMENTEE.match(ligne.strip())):
            f.commentees.add(c.group(1))
    return f


def natures(modele: Fichier) -> dict[str, str]:
    if not modele.valeurs:
        raise Erreur("aucune variable dans le modèle")
    return {nom: nature(nom) for nom in modele.valeurs}


def ecrire_nouveau(chemin: Path, contenu: str) -> None:
    """Création exclusive (jamais d'écrasement), droits 600 dès la création."""
    try:
        fd = os.open(chemin, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    except FileExistsError:
        raise Erreur(f"{chemin.name} existe déjà : rien n'a été écrasé. Contrôle : --verifier ; variables manquantes : "
                     "--completer. Pour repartir de zéro, supprimez-le d'abord (voir docs/guide-deploiement.md, "
                     "réinitialisation : les bases déjà créées gardent les anciens mots de passe).") from None
    with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as sortie:
        sortie.write(contenu)


def sans_mention_dev(ligne: str) -> str:
    """Commentaire recopié du modèle, sans la mention « valeur de DEV » : les valeurs de .env sont tirées au hasard."""
    if not ligne.startswith("#"):
        return ligne
    return re.sub(r"\s*\((?:Valeur de )?DEV uniquement\)|\s*(?:Valeur de )?DEV uniquement\.", "", ligne)


def entete(action: str) -> str:
    return (f"# {action} par scripts/generer-env.py le {date.today().isoformat()} : secrets aléatoires propres à cette\n"
            "# installation (commentaires repris de .env.example). Ne jamais versionner, partager ni afficher ce fichier.")


def generer(modele_chemin: Path, cible: Path) -> int:
    modele = lire(modele_chemin)
    sortes = natures(modele)
    lignes = [entete("Créé")]
    for ligne in modele.lignes:
        if ligne.startswith("# Copier vers .env"):
            continue
        m = ACTIVE.match(ligne.strip())
        lignes.append(f"{m.group(1)}={valeur(m.group(1), sortes[m.group(1)], modele.valeurs[m.group(1)])}" if m
                      else sans_mention_dev(ligne))
    ecrire_nouveau(cible, "\n".join(lignes) + "\n")
    generees = [n for n, s in sortes.items() if s != "reprise"]
    reprises = [n for n, s in sortes.items() if s == "reprise"]
    print(f"{cible.name} créé (droits 600) : {len(generees)} secrets tirés au hasard, {len(reprises)} valeurs reprises "
          "de .env.example. Aucune valeur n'est affichée.")
    print("  générés : " + ", ".join(generees))
    print("  repris  : " + ", ".join(reprises))
    print(f"Mot de passe de la première connexion de l'administrateur : ligne DOP_ADMIN_PASSWORD de {cible.name}.")
    return 0


def commentaires_au_dessus(lignes: list[str], nom: str) -> list[str]:
    """Commentaires placés juste au-dessus de la variable dans le modèle (son explication)."""
    for i, ligne in enumerate(lignes):
        m = ACTIVE.match(ligne.strip())
        if m and m.group(1) == nom:
            debut = i
            while debut > 0 and lignes[debut - 1].startswith("#") and not COMMENTEE.match(lignes[debut - 1]):
                debut -= 1
            return [sans_mention_dev(lignes[j]) for j in range(debut, i) if not lignes[j].startswith("# Copier vers .env")]
    return []


def completer(modele_chemin: Path, cible: Path) -> int:
    if not cible.exists():
        return generer(modele_chemin, cible)
    modele = lire(modele_chemin)
    sortes = natures(modele)
    actuel = lire(cible)
    manquantes = [n for n in modele.valeurs if n not in actuel.valeurs]
    if not manquantes:
        print(f"{cible.name} contient déjà toutes les variables de .env.example : rien à ajouter.")
        return 0
    brut = cible.read_bytes()
    fin = "\r\n" if b"\r\n" in brut else "\n"
    bloc = ["", *entete("Complété").split("\n")]
    for nom in manquantes:
        bloc += commentaires_au_dessus(modele.lignes, nom)
        bloc.append(f"{nom}={valeur(nom, sortes[nom], modele.valeurs[nom])}")
    separateur = "" if not brut or brut.endswith(b"\n") else fin
    with open(cible, "a", encoding="utf-8", newline="") as sortie:
        sortie.write(separateur + fin.join(bloc) + fin)
    print(f"{cible.name} complété : {len(manquantes)} variable(s) ajoutée(s), les autres sont inchangées. "
          "Aucune valeur n'est affichée.")
    print("  ajoutées : " + ", ".join(manquantes))
    if any(n.endswith("_DB_PASSWORD") or n == "POSTGRES_PASSWORD" for n in manquantes):
        print("Attention : PostgreSQL ne lit ses mots de passe qu'à la création de son volume. Si la plateforme a déjà "
              "démarré, voir docs/guide-deploiement.md (dépannage, « password authentication failed »).")
    return 0


def problemes_de_format(nom: str, sorte: str, v: str) -> list[str]:
    if sorte == "cle":
        try:
            if len(base64.b64decode(v, validate=True)) != 32:
                raise ValueError
        except (binascii.Error, ValueError):
            return [f"{nom} : doit faire 32 octets encodés en Base64 (clé AES-256)"]
    if sorte == "jwt" and len(v.encode("utf-8")) < 32:
        return [f"{nom} : 32 octets au moins"]
    if sorte in ("admin", "mot-de-passe"):
        mini, maxi = BORNES.get(nom, (MOT_DE_PASSE_MIN, 72))
        if not mini <= len(v.encode("utf-8")) <= maxi:
            return [f"{nom} : de {mini} à {maxi} caractères"]
    if nom in DANS_UNE_ADRESSE and not SURE_DANS_UNE_ADRESSE.match(v):
        return [f"{nom} : lettres, chiffres et « . _ ~ - » seulement (le mot de passe est placé dans une adresse)"]
    return []


def non_ignore_par_git(cible: Path) -> bool | None:
    """True si git suit déjà le fichier ou ne l'ignore pas ; None si git est absent ou hors d'un dépôt."""
    git = shutil.which("git")
    if not git:
        return None
    try:
        dans_depot = subprocess.run([git, "-C", str(cible.parent), "rev-parse", "--is-inside-work-tree"],
                                    check=False, capture_output=True, text=True, timeout=10)
        if dans_depot.returncode != 0 or dans_depot.stdout.strip() != "true":
            return None
        # Code 0 : ignoré et non suivi. Un fichier déjà suivi n'est jamais « ignoré » (code 1).
        ignore = subprocess.run([git, "-C", str(cible.parent), "check-ignore", "-q", cible.name],
                                check=False, capture_output=True, timeout=10)
    except (OSError, subprocess.SubprocessError):
        return None
    return ignore.returncode == 1


def verifier(modele_chemin: Path, cible: Path) -> int:
    modele = lire(modele_chemin)
    sortes = natures(modele)
    if not cible.exists():
        raise Erreur(f"{cible} introuvable : python3 scripts/generer-env.py le crée")
    actuel = lire(cible)
    problemes: list[str] = []
    avertissements: list[str] = []
    for nom, sorte in sortes.items():
        if nom not in actuel.valeurs:
            problemes.append(f"{nom} : absente (python3 scripts/generer-env.py --completer l'ajoute)")
            continue
        v = actuel.valeurs[nom]
        if not v:
            if nom not in FACULTATIVES:
                problemes.append(f"{nom} : vide")
            continue
        if sorte != "reprise" and v == modele.valeurs[nom]:
            problemes.append(f"{nom} : valeur de DEV de .env.example, à remplacer")
            continue
        problemes += problemes_de_format(nom, sorte, v)
    connues = set(modele.valeurs) | modele.commentees
    for nom in sorted(set(actuel.valeurs) - connues):
        avertissements.append(f"{nom} : inconnue de .env.example (ancienne variable ?), ignorée par la plateforme")
    if os.name == "posix" and cible.stat().st_mode & 0o077:
        avertissements.append(f"{cible.name} lisible par d'autres comptes de la machine : chmod 600 {cible.name}")
    if non_ignore_par_git(cible):
        problemes.append(f"{cible.name} n'est pas ignoré par git, ou déjà suivi : risque de le publier (voir .gitignore)")
    for a in avertissements:
        print(f"AVERTISSEMENT - {a}")
    if problemes:
        for p in problemes:
            print(f"ERREUR - {p}")
        print(f"{cible.name} : {len(problemes)} erreur(s) ; aucune valeur n'est affichée.")
        return 1
    print(f"OK : {cible.name} complet ({len(sortes)} variables de .env.example), aucune valeur de DEV, formats valides.")
    return 0


def main(argv: list[str] | None = None) -> int:
    parseur = argparse.ArgumentParser(
        prog="generer-env.py", description=__doc__.split("\n\n", 1)[0],
        epilog="Sans option : crée le fichier. Aucune valeur n'est jamais affichée. Voir docs/guide-deploiement.md.")
    action = parseur.add_mutually_exclusive_group()
    action.add_argument("--verifier", action="store_true",
                        help="contrôle un fichier existant : variables manquantes ou vides, valeurs de DEV, formats")
    action.add_argument("--completer", action="store_true",
                        help="ajoute les variables manquantes (valeurs tirées au hasard), sans toucher aux autres")
    parseur.add_argument("--fichier", type=Path, default=FICHIER, help="fichier visé (défaut : .env à la racine)")
    parseur.add_argument("--modele", type=Path, default=MODELE, help="modèle (défaut : .env.example à la racine)")
    args = parseur.parse_args(argv)
    try:
        if args.verifier:
            return verifier(args.modele, args.fichier)
        if args.completer:
            return completer(args.modele, args.fichier)
        return generer(args.modele, args.fichier)
    except Erreur as e:
        print(f"generer-env : {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
