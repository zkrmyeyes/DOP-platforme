package ma.ensa.dop.workflow;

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
 * S54 / NF-03 - Matrice des accès de workflow-service, éprouvée pour chaque rôle avec de vrais jetons signés
 * (cf. docs/rbac-abac.md). Tout nouveau point d'entrée doit y être déclaré, sinon le build échoue.
 * Contexte Spring distinct ("dop.test.contexte") : les appels autorisés n'affectent pas les autres tests.
 */
@SpringBootTest(properties = {"dop.jwt.secret=" + MatriceAcces.SECRET_TEST, "dop.test.contexte=matrice-acces"})
@AutoConfigureMockMvc
class MatriceAccesTests {
    @Autowired ApplicationContext contexte;
    @Autowired MockMvc mvc;

    @TestFactory
    Stream<DynamicNode> chaque_point_d_entree_respecte_la_matrice_des_acces() {
        MatriceAcces m = MatriceAcces.pour(contexte, mvc);
        // magistrat : dossiers de suivi de SON ressort (autre ressort : 404, DossiersFlowTests)
        m.reserve("GET /dossiers", MAGISTRAT).ressortExige();
        m.reserve("GET /dossiers/{id}", MAGISTRAT).ressortExige();
        m.reserve("GET /dossiers/{id}/historique", MAGISTRAT).ressortExige();
        m.reserve("POST /dossiers/{id}/examen", MAGISTRAT).ressortExige();
        m.reserve("POST /dossiers/{id}/observations", MAGISTRAT).ressortExige()
            .corps("{\"texte\":\"Merci de préciser l'origine des fonds.\"}");
        m.reserve("POST /dossiers/{id}/cloture", MAGISTRAT).ressortExige()
            .corps("{\"motif\":\"Déclaration conforme après examen\"}");
        m.reserve("POST /dossiers/{id}/transmission-parquet", MAGISTRAT).ressortExige()
            .corps("{\"motif\":\"Défaut de dépôt après mise en demeure\"}");
        // S32/S33 : rapprochement du dossier avec les administrations, qualification des écarts
        m.reserve("GET /dossiers/{id}/rapprochement", MAGISTRAT).ressortExige();
        m.reserve("POST /dossiers/{id}/ecarts/{ecartId}/decision", MAGISTRAT).ressortExige()
            .corps("{\"decision\":\"FAUX_POSITIF\",\"motif\":\"Homonyme : CIN différent\"}");
        // S31 : dépôt du résultat par reconciliation-service (compte de service, réseau interne)
        m.interne("POST /interne/rapprochements", "reconciliation-service").corps("""
            {"declarationId":1,"numeroDepot":"DOP-2026-000001","ressort":"CRC_RABAT","sources":["DGI"],"ecarts":[]}""");
        // l'agent : SES dossiers seulement (404 sinon)
        m.reserve("GET /mes-dossiers", DECLARANT);
        m.reserve("GET /mes-dossiers/{id}", DECLARANT);
        m.reserve("POST /mes-dossiers/{id}/observations/{observationId}/reponse", DECLARANT)
            .corps("{\"texte\":\"Voici les précisions demandées.\"}");
        // paramètres légaux (S73)
        m.authentifie("GET /parametres-legaux");
        m.reserve("PUT /parametres-legaux/{code}", ADMIN).corps("{\"valeur\":30}");
        return m.verifications();
    }
}
