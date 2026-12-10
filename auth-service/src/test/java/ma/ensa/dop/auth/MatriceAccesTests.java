package ma.ensa.dop.auth;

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
 * S54 / NF-03 - Matrice des accès de auth-service, éprouvée pour chaque rôle avec de vrais jetons signés
 * (cf. docs/rbac-abac.md). Tout nouveau point d'entrée doit y être déclaré, sinon le build échoue.
 * Contexte Spring distinct ("dop.test.contexte") : les appels autorisés n'affectent pas les autres tests.
 */
// compte administrateur initial = sujet du jeton ADMIN de la matrice : ses actions sur lui-même répondent 409
@SpringBootTest(properties = {"dop.jwt.secret=" + MatriceAcces.SECRET_TEST, "dop.test.contexte=matrice-acces",
    "dop.admin.email=admin@matrice.test", "dop.admin.password=Admin12345"})
@AutoConfigureMockMvc
class MatriceAccesTests {
    private static final String CODE = "{\"code\":\"123456\"}";

    @Autowired ApplicationContext contexte;
    @Autowired MockMvc mvc;

    @TestFactory
    Stream<DynamicNode> chaque_point_d_entree_respecte_la_matrice_des_acces() {
        MatriceAcces m = MatriceAcces.pour(contexte, mvc);
        // étapes de connexion : la preuve est dans le corps (mot de passe, jeton intermédiaire + code, lien)
        for (String etape : new String[]{"POST /auth/register", "POST /auth/login", "POST /auth/mot-de-passe/initial",
                "POST /auth/mot-de-passe/oubli", "POST /auth/mot-de-passe/reinitialisation", "POST /auth/mfa/verify",
                "POST /auth/mfa/enrolement", "POST /auth/mfa/enrolement/activation"})
            m.publique(etape).corps("{}");
        // double authentification de son propre compte
        m.authentifie("POST /auth/mfa/setup");
        m.authentifie("POST /auth/mfa/enable").corps(CODE);
        m.authentifie("POST /auth/mfa/disable").corps(CODE);
        // administration des comptes
        m.reserve("GET /auth/users", ADMIN);
        m.reserve("POST /auth/users", ADMIN).corps("{\"email\":\"nouveau.compte@matrice.test\",\"role\":\"DECLARANT\"}");
        m.reserve("PUT /auth/users/{id}/statut", ADMIN).corps("{\"actif\":true}");
        m.reserve("PUT /auth/users/{id}/role", ADMIN).corps("{\"role\":\"DECLARANT\"}");
        m.reserve("PUT /auth/users/{id}/ressort", ADMIN).corps("{\"ressort\":\"CRC_RABAT\"}");
        m.reserve("PUT /auth/users/{id}/mot-de-passe", ADMIN);
        m.reserve("DELETE /auth/users/{id}/mfa", ADMIN);
        return m.verifications();
    }
}
