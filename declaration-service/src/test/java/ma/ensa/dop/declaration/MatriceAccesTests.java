package ma.ensa.dop.declaration;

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
import static ma.ensa.dop.commons.test.MatriceAcces.Role.DECLARANT;
import static ma.ensa.dop.commons.test.MatriceAcces.Role.MAGISTRAT;

/**
 * S54 / NF-03 - Matrice des accès de declaration-service, éprouvée pour chaque rôle avec de vrais jetons signés
 * (cf. docs/rbac-abac.md). Tout nouveau point d'entrée doit y être déclaré, sinon le build échoue.
 * Contexte Spring distinct ("dop.test.contexte") : les appels autorisés n'affectent pas les autres tests.
 */
@SpringBootTest(properties = {"dop.jwt.secret=" + MatriceAcces.SECRET_TEST, "dop.test.contexte=matrice-acces"})
@AutoConfigureMockMvc
class MatriceAccesTests {
    private static final String BENEFICIAIRE =
        "{\"lienParente\":\"CONJOINT\",\"nom\":\"Alaoui\",\"prenom\":\"Sara\",\"dateNaissance\":\"1990-04-23\"}";
    private static final String BIEN_IMMOBILIER = "{\"adresse\":\"12 avenue Mohammed V, Rabat\",\"superficie\":120.5,"
        + "\"valeur\":950000,\"modeAcquisition\":\"ACHAT\"}";
    private static final String BIEN_MOBILIER =
        "{\"categorie\":\"VEHICULE\",\"designation\":\"Voiture Dacia Logan 2021\",\"valeurEstimee\":150000}";
    private static final String REVENU =
        "{\"categorie\":\"TRAITEMENT_SALAIRE\",\"source\":\"Ministère X\",\"montantAnnuel\":240000}";

    /** Section d'une déclaration (bénéficiaires, biens, revenus) : réservée à l'agent qui la remplit. */
    private static void sousRessource(MatriceAcces m, String section, String variable, String corps) {
        String base = "/declarations/{declarationId}/" + section;
        m.reserve("POST " + base, DECLARANT).corps(corps);
        m.reserve("GET " + base, DECLARANT);
        m.reserve("PUT " + base + "/{" + variable + "}", DECLARANT).corps(corps);
        m.reserve("DELETE " + base + "/{" + variable + "}", DECLARANT);
    }

    @Autowired ApplicationContext contexte;
    @Autowired MockMvc mvc;

    @TestFactory
    Stream<DynamicNode> chaque_point_d_entree_respecte_la_matrice_des_acces() {
        MatriceAcces m = MatriceAcces.pour(contexte, mvc);
        // l'agent assujetti, sur SES déclarations seulement (404 sinon : ConfidentialiteTests et *FlowTests)
        m.reserve("POST /declarations", DECLARANT).corps("{\"type\":\"INITIALE\"}");
        m.reserve("GET /declarations", DECLARANT);
        m.reserve("GET /declarations/historique", DECLARANT);
        m.reserve("GET /declarations/{id}", DECLARANT);
        m.reserve("PATCH /declarations/{id}/brouillon", DECLARANT).corps("{\"observations\":\"Rien à signaler\"}");
        m.reserve("POST /declarations/{id}/soumission", DECLARANT).corps("{\"attestationSurLHonneur\":true}");
        sousRessource(m, "beneficiaires", "beneficiaireId", BENEFICIAIRE);
        sousRessource(m, "biens-immobiliers", "bienId", BIEN_IMMOBILIER);
        sousRessource(m, "biens-mobiliers", "bienId", BIEN_MOBILIER);
        sousRessource(m, "revenus", "revenuId", REVENU);
        // magistrat : déclarations déposées de SON ressort (autre ressort : 404, ExamenFlowTests)
        m.reserve("GET /declarations/examen/{id}", MAGISTRAT).ressortExige();
        // paramètres légaux (S73)
        m.authentifie("GET /declarations/parametres-legaux");
        m.reserve("PUT /declarations/parametres-legaux/{code}", ADMIN).corps("{\"valeur\":30}");
        // S31 : biens et revenus d'une déclaration déposée, réservés au compte de service de reconciliation-service
        m.interne("GET /interne/declarations/{id}/rapprochement", "reconciliation-service");
        return m.verifications();
    }
}
