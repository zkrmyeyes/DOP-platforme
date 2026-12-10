package ma.ensa.dop.assujettis;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * S65 - Confidentialité des listes d'assujettis, vérifiée sur tous les endpoints découverts automatiquement :
 * l'administrateur et le magistrat n'y ont aucun accès (403) ; un déclarant n'accède qu'à sa propre
 * vérification ; l'autorité de tutelle gère les listes mais ne passe pas pour un déclarant ; sans jeton : 401.
 */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class ConfidentialiteTests {
    private static final String FORMULAIRE = """
        {"cin":"AB123456","nom":"Alaoui","prenom":"Sara","email":"sara@test.ma",
         "fonction":"Chef de service","organisme":"Ministère X","dateEntreeFonction":"2026-03-15",
         "categorie":"FONCTIONNAIRE_ETAT","ressort":"CRC_RABAT"}""";
    private static final String CATEGORIE = "{\"categorie\":\"FONCTIONNAIRE_ETAT\"}";
    private static final Set<String> RESERVES_AU_DECLARANT = Set.of("GET /assujettis/me/verification");

    @Autowired MockMvc mvc;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping routes;

    private static RequestPostProcessor as(String role) {
        return jwt().jwt(j -> j.subject(role.toLowerCase() + "@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    record Endpoint(HttpMethod methode, String motif, boolean multipart) {
        String cle() { return methode.name() + " " + motif; }
    }

    private List<Endpoint> endpointsMetier() {
        List<Endpoint> liste = new ArrayList<>();
        for (RequestMappingInfo info : routes.getHandlerMethods().keySet()) {
            boolean multipart = info.getConsumesCondition().getConsumableMediaTypes().contains(MediaType.MULTIPART_FORM_DATA);
            for (String motif : info.getPatternValues()) {
                if (!motif.startsWith("/assujettis")) continue;
                if (motif.startsWith("/assujettis/parametres-legaux")) continue;   // délais légaux (S73) : ParametresLegauxTests
                for (RequestMethod m : info.getMethodsCondition().getMethods()) liste.add(new Endpoint(m.asHttpMethod(), motif, multipart));
            }
        }
        assertThat(liste).as("endpoints découverts").hasSizeGreaterThanOrEqualTo(6);
        return liste;
    }

    private int statut(Endpoint e, RequestPostProcessor qui) throws Exception {
        MockHttpServletRequestBuilder r;
        String url = e.motif().replaceAll("\\{[^}]+}", "1");             // variables de chemin : un id quelconque
        if (e.multipart()) {
            r = multipart(url).file(new MockMultipartFile("file", "liste.csv", "text/csv",
                "cin,nom,prenom,email,fonction,organisme,date_entree_fonction,categorie,ressort\n"
                    .getBytes(StandardCharsets.UTF_8)));
        } else {
            r = request(e.methode(), url);
            if (e.methode() == HttpMethod.POST) r.contentType(MediaType.APPLICATION_JSON).content(FORMULAIRE);
            if (e.methode() == HttpMethod.PATCH) r.contentType(MediaType.APPLICATION_JSON).content(CATEGORIE);
        }
        if (qui != null) r.with(qui);
        return mvc.perform(r).andReturn().getResponse().getStatus();
    }

    @Test void the_administrator_has_no_access_to_business_lists() throws Exception {
        for (Endpoint e : endpointsMetier())
            assertThat(statut(e, as("ADMIN"))).as("ADMIN sur %s", e.cle()).isEqualTo(403);
    }

    @Test void magistrates_have_no_access_to_the_lists() throws Exception {
        for (Endpoint e : endpointsMetier())
            assertThat(statut(e, as("MAGISTRAT"))).as("MAGISTRAT sur %s", e.cle()).isEqualTo(403);
    }

    @Test void a_declarant_only_reaches_his_own_verification() throws Exception {
        for (Endpoint e : endpointsMetier()) {
            int attendu = RESERVES_AU_DECLARANT.contains(e.cle()) ? 200 : 403;
            assertThat(statut(e, as("DECLARANT"))).as("DECLARANT sur %s", e.cle()).isEqualTo(attendu);
        }
    }

    @Test void the_supervisory_authority_manages_lists_but_is_not_a_declarant() throws Exception {
        for (Endpoint e : endpointsMetier()) {
            int obtenu = statut(e, as("AUTORITE_TUTELLE"));
            if (RESERVES_AU_DECLARANT.contains(e.cle())) assertThat(obtenu).as("TUTELLE sur %s", e.cle()).isEqualTo(403);
            else assertThat(obtenu).as("TUTELLE sur %s", e.cle()).isNotIn(401, 403);
        }
    }

    @Test void without_a_token_every_endpoint_answers_401() throws Exception {
        for (Endpoint e : endpointsMetier())
            assertThat(statut(e, null)).as("sans jeton sur %s", e.cle()).isEqualTo(401);
    }
}
