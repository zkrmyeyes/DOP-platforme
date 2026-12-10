package ma.ensa.dop.document;

import ma.ensa.dop.commons.test.MatriceAcces;
import ma.ensa.dop.document.client.DeclarationsClient;
import org.junit.jupiter.api.DynamicNode;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.stream.Stream;

import static ma.ensa.dop.commons.test.MatriceAcces.Role.DECLARANT;
import static ma.ensa.dop.commons.test.MatriceAcces.Role.MAGISTRAT;

/**
 * S54 / NF-03 - Matrice des accès de document-service, éprouvée pour chaque rôle avec de vrais jetons signés
 * (cf. docs/rbac-abac.md). Tout nouveau point d'entrée doit y être déclaré, sinon le build échoue.
 * Contexte Spring distinct ("dop.test.contexte") : les appels autorisés n'affectent pas les autres tests.
 */
@SpringBootTest(properties = {"dop.jwt.secret=" + MatriceAcces.SECRET_TEST, "dop.test.contexte=matrice-acces"})
@AutoConfigureMockMvc
class MatriceAccesTests {
    private static final String PDF = "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\ntrailer << >>\n%%EOF\n";

    @Autowired ApplicationContext contexte;
    @Autowired MockMvc mvc;
    /** declaration-service n'est pas démarré ici : il ne connaît aucune déclaration (404 pour les rôles autorisés). */
    @MockitoBean DeclarationsClient declarations;

    @TestFactory
    Stream<DynamicNode> chaque_point_d_entree_respecte_la_matrice_des_acces() {
        MatriceAcces m = MatriceAcces.pour(contexte, mvc);
        // pièces justificatives et récépissé : l'agent, sur SES déclarations (PiecesFlowTests, RecepisseFlowTests)
        m.reserve("POST /declarations/{declarationId}/pieces", DECLARANT).fichier("fichiers", "piece.pdf", "application/pdf", PDF);
        m.reserve("GET /declarations/{declarationId}/pieces", DECLARANT);
        m.reserve("GET /declarations/{declarationId}/pieces/{pieceId}", DECLARANT);
        m.reserve("DELETE /declarations/{declarationId}/pieces/{pieceId}", DECLARANT);
        m.reserve("GET /declarations/{declarationId}/recepisse", DECLARANT);
        // magistrat, en lecture seule, dans SON ressort (ExamenPiecesTests)
        m.reserve("GET /examen/declarations/{declarationId}/pieces", MAGISTRAT).ressortExige();
        m.reserve("GET /examen/declarations/{declarationId}/pieces/{pieceId}", MAGISTRAT).ressortExige();
        return m.verifications();
    }
}
