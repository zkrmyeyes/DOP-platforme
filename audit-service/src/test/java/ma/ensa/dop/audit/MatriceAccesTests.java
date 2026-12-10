package ma.ensa.dop.audit;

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

/**
 * S54 / NF-03 - Matrice des accès de audit-service, éprouvée pour chaque rôle avec de vrais jetons signés
 * (cf. docs/rbac-abac.md). Tout nouveau point d'entrée doit y être déclaré, sinon le build échoue.
 * Contexte Spring distinct ("dop.test.contexte") : les appels autorisés n'affectent pas les autres tests.
 */
@SpringBootTest(properties = {"dop.jwt.secret=" + MatriceAcces.SECRET_TEST, "dop.test.contexte=matrice-acces"})
@AutoConfigureMockMvc
class MatriceAccesTests {
    private static final String EVENEMENT =
        "{\"action\":\"CONSULTATION\",\"resource\":\"/declarations/1\",\"details\":\"matrice des accès\"}";

    @Autowired ApplicationContext contexte;
    @Autowired MockMvc mvc;

    @TestFactory
    Stream<DynamicNode> chaque_point_d_entree_respecte_la_matrice_des_acces() {
        MatriceAcces m = MatriceAcces.pour(contexte, mvc);
        // l'acteur enregistré est toujours celui du jeton : nul ne peut écrire au nom d'un autre
        m.authentifie("POST /audit/events").corps(EVENEMENT);
        m.reserve("GET /audit/events", ADMIN);
        m.reserve("GET /audit/events/verify", ADMIN);
        return m.verifications();
    }
}
