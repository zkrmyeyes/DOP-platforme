package ma.ensa.dop.declaration;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * S65 - Confidentialité des déclarations (RG-08, art. 12-13 de la loi 54-06), vérifiée sur TOUS les endpoints
 * du service, découverts automatiquement : un endpoint ajouté demain est couvert sans écrire de test.
 * - l'administrateur, le magistrat et l'autorité de tutelle n'accèdent à aucun endpoint des déclarants (403) ;
 * - un déclarant n'atteint jamais la déclaration d'un autre (404 : l'existence n'est même pas révélée) ;
 * - sans jeton : 401.
 * L'espace magistrat (/declarations/examen/**, S26) a ses propres refus, testés dans ExamenFlowTests.
 */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class ConfidentialiteTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    /** Corps valides par endpoint : un refus doit venir du contrôle d'accès, pas d'une erreur de saisie. */
    private static final Map<String, String> CORPS = Map.of(
        "POST /declarations", "{\"type\":\"INITIALE\"}",
        "PATCH /declarations/{id}/brouillon", "{\"observations\":\"x\"}",
        "POST /declarations/{id}/soumission", "{\"attestationSurLHonneur\":true}",
        "POST /declarations/{declarationId}/biens-immobiliers",
            "{\"adresse\":\"1 rue A\",\"superficie\":50,\"valeur\":100000,\"modeAcquisition\":\"ACHAT\"}",
        "POST /declarations/{declarationId}/biens-mobiliers",
            "{\"categorie\":\"VEHICULE\",\"designation\":\"Voiture\",\"valeurEstimee\":50000}",
        "POST /declarations/{declarationId}/revenus",
            "{\"categorie\":\"TRAITEMENT_SALAIRE\",\"source\":\"Ministère\",\"montantAnnuel\":100000}",
        "POST /declarations/{declarationId}/beneficiaires",
            "{\"lienParente\":\"CONJOINT\",\"nom\":\"A\",\"prenom\":\"B\",\"dateNaissance\":\"1980-01-01\"}");

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;
    @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping routes;

    private long declarationDeSara;

    @BeforeEach void preparer() throws Exception {
        declarations.deleteAll();
        String json = mvc.perform(post("/declarations").with(declarant("sara@test.ma")).contentType(JSON)
            .content("{\"type\":\"INITIALE\"}")).andReturn().getResponse().getContentAsString();
        declarationDeSara = ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor declarant(String email) { return as("DECLARANT", email); }

    /** Un endpoint métier : méthode HTTP + motif de chemin. */
    record Endpoint(HttpMethod methode, String motif) {
        String cle() { return methode.name() + " " + motif; }
        String chemin(long declarationId) {
            return motif.replace("{id}", Long.toString(declarationId))
                .replace("{declarationId}", Long.toString(declarationId))
                .replaceAll("\\{[^}]+}", "1");                       // sous-ressource : identifiant quelconque
        }
    }

    private List<Endpoint> endpointsMetier() {
        List<Endpoint> liste = new ArrayList<>();
        for (RequestMappingInfo info : routes.getHandlerMethods().keySet()) {
            for (String motif : info.getPatternValues()) {
                if (!motif.startsWith("/declarations")) continue;
                if (motif.startsWith("/declarations/examen")) continue;   // espace magistrat (S26) : voir ExamenFlowTests
                if (motif.startsWith("/declarations/parametres-legaux")) continue;   // délais légaux (S73) : ParametresLegauxTests
                for (RequestMethod m : info.getMethodsCondition().getMethods()) liste.add(new Endpoint(m.asHttpMethod(), motif));
            }
        }
        assertThat(liste).as("endpoints découverts").hasSizeGreaterThanOrEqualTo(20);
        return liste;
    }

    private MockHttpServletRequestBuilder requete(Endpoint e, long declarationId) {
        MockHttpServletRequestBuilder r = request(e.methode(), e.chemin(declarationId));
        if (e.methode() == HttpMethod.POST || e.methode() == HttpMethod.PUT || e.methode() == HttpMethod.PATCH) {
            String corps = CORPS.get(e.cle());
            if (corps == null) corps = CORPS.get("POST " + e.motif().replaceAll("/\\{[^}]+}$", ""));   // PUT d'une sous-ressource
            assertThat(corps).as("corps d'exemple manquant pour %s : l'ajouter dans CORPS", e.cle()).isNotNull();
            r.contentType(JSON).content(corps);
        }
        return r;
    }

    private int statut(Endpoint e, RequestPostProcessor qui) throws Exception {
        MockHttpServletRequestBuilder r = requete(e, declarationDeSara);
        if (qui != null) r.with(qui);
        return mvc.perform(r).andReturn().getResponse().getStatus();
    }

    @Test void the_administrator_has_no_access_to_any_declaration_content() throws Exception {
        for (Endpoint e : endpointsMetier())
            assertThat(statut(e, as("ADMIN", "admin@test.ma"))).as("ADMIN sur %s", e.cle()).isEqualTo(403);
    }

    @Test void magistrates_and_supervisory_authority_cannot_use_declarant_endpoints() throws Exception {
        for (Endpoint e : endpointsMetier()) {
            assertThat(statut(e, as("MAGISTRAT", "juge@test.ma"))).as("MAGISTRAT sur %s", e.cle()).isEqualTo(403);
            assertThat(statut(e, as("AUTORITE_TUTELLE", "tutelle@test.ma"))).as("TUTELLE sur %s", e.cle()).isEqualTo(403);
        }
    }

    @Test void a_declarant_never_reaches_another_declarants_declaration() throws Exception {
        for (Endpoint e : endpointsMetier()) {
            if (!e.motif().contains("{")) continue;                 // endpoints de collection : filtrés par propriétaire
            assertThat(statut(e, declarant("omar@test.ma"))).as("autre déclarant sur %s", e.cle()).isEqualTo(404);
        }
    }

    @Test void collections_only_list_my_own_declarations() throws Exception {
        String miennes = mvc.perform(request(HttpMethod.GET, "/declarations").with(declarant("omar@test.ma")))
            .andReturn().getResponse().getContentAsString();
        String historique = mvc.perform(request(HttpMethod.GET, "/declarations/historique").with(declarant("omar@test.ma")))
            .andReturn().getResponse().getContentAsString();
        assertThat(miennes).isEqualTo("[]");
        assertThat(historique).isEqualTo("[]");
    }

    @Test void without_a_token_every_endpoint_answers_401() throws Exception {
        for (Endpoint e : endpointsMetier())
            assertThat(statut(e, null)).as("sans jeton sur %s", e.cle()).isEqualTo(401);
    }

    @Test void the_owner_does_reach_her_declaration() throws Exception {
        assertThat(statut(new Endpoint(HttpMethod.GET, "/declarations/{id}"), declarant("sara@test.ma"))).isEqualTo(200);
        assertThat(statut(new Endpoint(HttpMethod.GET, "/declarations/{declarationId}/revenus"), declarant("sara@test.ma")))
            .isEqualTo(200);
    }
}
