package ma.ensa.dop.assujettis;

import ma.ensa.dop.commons.test.MatriceAcces;
import org.junit.jupiter.api.DynamicNode;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.web.servlet.MockMvc;

import java.util.stream.Stream;

import static ma.ensa.dop.commons.test.MatriceAcces.Role.ADMIN;
import static ma.ensa.dop.commons.test.MatriceAcces.Role.AUTORITE_TUTELLE;
import static ma.ensa.dop.commons.test.MatriceAcces.Role.DECLARANT;
import static ma.ensa.dop.commons.test.MatriceAcces.Role.MAGISTRAT;

/**
 * S54 / NF-03 - Matrice des accès de assujettis-service, éprouvée pour chaque rôle avec de vrais jetons signés
 * (cf. docs/rbac-abac.md). Tout nouveau point d'entrée doit y être déclaré, sinon le build échoue.
 * Contexte Spring distinct ("dop.test.contexte") : les appels autorisés n'affectent pas les autres tests.
 */
@SpringBootTest(properties = {"dop.jwt.secret=" + MatriceAcces.SECRET_TEST, "dop.test.contexte=matrice-acces"})
@AutoConfigureMockMvc
class MatriceAccesTests {
    private static final String CSV = "cin,nom,prenom,email,fonction,organisme,date_entree_fonction,categorie,ressort\n"
        + "AB123456,Alaoui,Sara,sara@matrice.test,Chef de service,Ministère X,2025-03-15,FONCTIONNAIRE_ETAT,CRC_RABAT\n";
    private static final String ASSUJETTI = """
        {"cin":"CD654321","nom":"Benani","prenom":"Omar","email":"omar@matrice.test","fonction":"Directeur",
         "organisme":"Ministère Y","dateEntreeFonction":"2025-01-10","categorie":"FONCTIONNAIRE_ETAT","ressort":"CRC_RABAT"}""";

    @Autowired ApplicationContext contexte;
    @Autowired MockMvc mvc;

    @TestFactory
    Stream<DynamicNode> chaque_point_d_entree_respecte_la_matrice_des_acces() {
        MatriceAcces m = MatriceAcces.pour(contexte, mvc);
        // autorité de tutelle : listes d'assujettis (S65 : l'administrateur n'a aucun accès au contenu métier)
        m.reserve("POST /assujettis/import", AUTORITE_TUTELLE).fichier("file", "liste.csv", "text/csv", CSV);
        m.reserve("POST /assujettis", AUTORITE_TUTELLE).corps(ASSUJETTI);
        m.reserve("GET /assujettis", AUTORITE_TUTELLE);
        m.reserve("GET /assujettis/conformite", AUTORITE_TUTELLE);
        m.reserve("PATCH /assujettis/{id}/categorie", AUTORITE_TUTELLE).corps("{\"categorie\":\"FONCTIONNAIRE_ETAT\"}");
        m.reserve("GET /assujettis/imports", AUTORITE_TUTELLE);
        m.reserve("POST /assujettis/imports/{id}/validation", AUTORITE_TUTELLE);
        m.reserve("GET /assujettis/referentiels", AUTORITE_TUTELLE);
        m.reserve("GET /assujettis/echeances", AUTORITE_TUTELLE);
        // S74 : tableau de bord ; le magistrat n'y voit que son ressort (TableauDeBordFlowTests)
        m.reserve("GET /assujettis/tableau-de-bord", AUTORITE_TUTELLE, MAGISTRAT).ressortExige();
        // l'agent vérifie sa propre inscription (identité du jeton, jamais de la requête)
        m.reserve("GET /assujettis/me/verification", DECLARANT);
        // paramètres légaux (S73) : lus par tous, modifiés par l'administrateur
        m.authentifie("GET /assujettis/parametres-legaux");
        m.reserve("PUT /assujettis/parametres-legaux/{code}", ADMIN).corps("{\"valeur\":30}");
        // S31 : identité d'un agent pour le rapprochement, réservée au compte de service de reconciliation-service
        m.interne("POST /interne/assujettis/identite", "reconciliation-service").corps("{\"email\":\"agent@test.ma\"}");
        return m.verifications();
    }
}
