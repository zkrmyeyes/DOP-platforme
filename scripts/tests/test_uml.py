"""S75 (DODP-89) - Tests du dossier de conception UML (scripts/uml.py).

Les diagrammes du dépôt doivent être à jour et conformes au code ; chaque vérification doit aussi repérer l'erreur
qu'elle cible (diagramme sans image ou périmé, classe ou membre inventé, rôle oublié, appel HTTP inexistant).
"""
from __future__ import annotations

import base64
import importlib.util
import tempfile
import unittest
import zlib
from pathlib import Path
from unittest import mock

RACINE = Path(__file__).resolve().parents[2]
_spec = importlib.util.spec_from_file_location("uml", RACINE / "scripts" / "uml.py")
uml = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(uml)


def encoder(texte: str) -> str:
    """Encodage PlantUML du source embarqué dans un SVG : deflate brut, puis base64 à l'alphabet PlantUML."""
    compresseur = zlib.compressobj(9, zlib.DEFLATED, -15)
    brut = compresseur.compress(texte.encode("utf-8")) + compresseur.flush()
    return base64.b64encode(brut).decode().rstrip("=").translate(
        str.maketrans(uml._ALPHABET_BASE64, uml._ALPHABET_PLANTUML))


def svg_de(corps: str) -> str:
    return f'<svg xmlns="http://www.w3.org/2000/svg"><?plantuml {uml.PLANTUML_VERSION}?><?plantuml-src {encoder(corps)}?></svg>'


class DossierTemporaire:
    """docs/uml/ remplacé le temps d'un test par un dossier temporaire."""

    def __init__(self, diagrammes: dict[str, str], images: dict[str, str] | None = None):
        self.diagrammes, self.images = diagrammes, images

    def __enter__(self) -> Path:
        self._tmp = tempfile.TemporaryDirectory()
        dossier = Path(self._tmp.name)
        (dossier / "svg").mkdir()
        for nom, source in self.diagrammes.items():
            (dossier / f"{nom}.puml").write_text(source, encoding="utf-8")
            image = (self.images or {}).get(nom, svg_de(uml.corps(source)))
            if image is not None:
                (dossier / "svg" / f"{nom}.svg").write_text(image, encoding="utf-8")
        self._patchs = [mock.patch.object(uml, "DOSSIER_UML", dossier),
                        mock.patch.object(uml, "DOSSIER_SVG", dossier / "svg")]
        for p in self._patchs:
            p.start()
        return dossier

    def __exit__(self, *exc) -> None:
        for p in self._patchs:
            p.stop()
        self._tmp.cleanup()


class DiagrammesDuDepotTests(unittest.TestCase):
    def test_the_repository_diagrams_are_up_to_date_and_match_the_code(self):
        self.assertEqual([], uml.verifier())

    def test_the_dossier_has_use_case_class_and_sequence_diagrams(self):
        noms = [p.stem for p in uml.diagrammes()]
        self.assertGreaterEqual(sum("cas-utilisation" in n for n in noms), 1)
        self.assertGreaterEqual(sum("classes" in n for n in noms), 1)
        self.assertIn("09-sequence-soumission", noms)
        self.assertIn("10-sequence-controle-magistrat", noms)

    def test_the_four_actors_are_the_four_roles_of_the_application(self):
        self.assertEqual({"DECLARANT", "AUTORITE_TUTELLE", "MAGISTRAT", "ADMIN"}, uml.roles_application())

    def test_endpoints_are_read_from_spring_controllers_and_fastapi(self):
        connus = uml.points_d_entree()
        for attendu in ("POST /declarations/{}/soumission", "GET /dossiers", "POST /dossiers/{}/ecarts/{}/decision",
                        "POST /auth/mfa/verify", "POST /interne/rapprochements", "POST /interne/score",
                        "GET /mes-dossiers"):
            self.assertIn(attendu, connus)


class ImagesTests(unittest.TestCase):
    SOURCE = "@startuml\n' commentaire\nBob -> Alice : bonjour\n@enduml\n"

    def test_the_embedded_source_is_decoded(self):
        self.assertEqual("' commentaire\nBob -> Alice : bonjour", uml.source_embarque(svg_de(uml.corps(self.SOURCE))))

    def test_an_up_to_date_image_passes(self):
        with DossierTemporaire({"a": self.SOURCE}):
            self.assertEqual([], uml.verifier_images())

    def test_a_stale_image_is_reported(self):
        with DossierTemporaire({"a": self.SOURCE}, {"a": svg_de("Bob -> Alice : au revoir")}):
            erreurs = uml.verifier_images()
        self.assertEqual(1, len(erreurs))
        self.assertIn("n'est plus à jour", erreurs[0])

    def test_a_missing_or_orphan_image_is_reported(self):
        with DossierTemporaire({"a": self.SOURCE}, {"a": None}) as dossier:
            (dossier / "svg" / "ancien.svg").write_text(svg_de("x"), encoding="utf-8")
            erreurs = uml.verifier_images()
        self.assertTrue(any("a.svg manquant" in e for e in erreurs), erreurs)
        self.assertTrue(any("ancien.svg ne correspond à aucun .puml" in e for e in erreurs), erreurs)

    def test_an_error_image_is_reported(self):
        corps = uml.corps(self.SOURCE)
        image = svg_de(corps).replace("</svg>", "<text>Syntax Error?</text></svg>")
        with DossierTemporaire({"a": self.SOURCE}, {"a": image}):
            self.assertIn("erreur de syntaxe", uml.verifier_images()[0])

    def test_plantuml_is_refused_when_its_checksum_differs(self):
        with tempfile.TemporaryDirectory() as cache:
            jar = Path(cache) / f"plantuml-mit-{uml.PLANTUML_VERSION}.jar"
            jar.write_bytes(b"pas le vrai PlantUML")
            with self.assertRaises(uml.ErreurUml):
                uml.jar_plantuml(Path(cache))
            self.assertFalse(jar.exists())


class ConformiteAuCodeTests(unittest.TestCase):
    def test_invented_class_members_and_enum_values_are_reported(self):
        source = """@startuml
package "declaration-service" {
  class Declaration <<Entity>> {
    - numeroDepot : String
    - inexistant : String
    + soumettre(maintenant, categorie, ressort)
    + archiver()
  }
  enum StatutDeclaration {
    BROUILLON
    ARCHIVEE
  }
  class DeclarationFantome <<Service>>
}
@enduml
"""
        with DossierTemporaire({"05-classes-essai": source}):
            erreurs = uml.verifier_classes()
        self.assertEqual(4, len(erreurs), erreurs)
        for attendu in ("Declaration.inexistant", "Declaration.archiver", "StatutDeclaration.ARCHIVEE",
                        "DeclarationFantome introuvable"):
            self.assertTrue(any(attendu in e for e in erreurs), (attendu, erreurs))

    def test_python_classes_are_checked_too(self):
        source = """@startuml
package "scoring-service (Python)" {
  class ModeleRisque {
    + auc : float
    + evaluer(valeurs)
    + reentrainer()
  }
}
@enduml
"""
        with DossierTemporaire({"07-classes-essai": source}):
            erreurs = uml.verifier_classes()
        self.assertEqual(1, len(erreurs), erreurs)
        self.assertIn("ModeleRisque.reentrainer", erreurs[0])

    def test_a_role_without_actor_is_reported(self):
        source = """@startuml
actor "Déclarant" as DECLARANT
actor "Magistrat" as MAGISTRAT
actor "Autorité de tutelle" as AUTORITE_TUTELLE
@enduml
"""
        with DossierTemporaire({"01-cas-utilisation-essai": source}):
            erreurs = uml.verifier_acteurs()
        self.assertEqual(["rôles sans acteur dans les cas d'utilisation : ['ADMIN']"], erreurs)

    def test_an_http_call_that_does_not_exist_is_reported(self):
        source = """@startuml
UI -> WF : GET /workflow/dossiers?tri=risque
UI -> WF : POST /workflow/dossiers/{id}/examen
UI -> WF : DELETE /workflow/dossiers/{id}
REC -> SCO : POST /interne/score (7 nombres)
@enduml
"""
        with DossierTemporaire({"09-sequence-essai": source}):
            erreurs = uml.verifier_sequences()
        self.assertEqual(1, len(erreurs), erreurs)
        self.assertIn("DELETE /workflow/dossiers/{id}", erreurs[0])


if __name__ == "__main__":
    unittest.main()
