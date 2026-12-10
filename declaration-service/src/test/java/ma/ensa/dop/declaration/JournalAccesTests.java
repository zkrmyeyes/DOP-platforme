package ma.ensa.dop.declaration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S67 / S39 - Journal des accès : chaque création, modification et consultation (même refusée) produit une
 * entrée "qui, quoi, quand, IP d'origine" à destination d'audit-service, sans aucun contenu métier.
 */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class JournalAccesTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;
    @Autowired EvenementSortantRepository sortants;
    @Autowired ObjectMapper json;

    @BeforeEach void clean() { declarations.deleteAll(); sortants.deleteAll(); }

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor sara() { return as("DECLARANT", "sara@test.ma"); }

    /** Requête relayée par la gateway (réseau Docker interne) qui annonce l'IP du client. */
    private static RequestPostProcessor depuis(String ipClient) {
        return r -> { r.setRemoteAddr("172.18.0.20"); r.addHeader("X-Real-IP", ipClient); return r; };
    }

    private List<JsonNode> journal() throws Exception {
        List<JsonNode> entrees = new ArrayList<>();
        for (EvenementSortant e : sortants.findAll()) {
            assertThat(e.getCleRoutage()).isEqualTo("audit.declaration-service");
            entrees.add(json.readTree(e.getContenu()));
        }
        return entrees;
    }

    @Test void creation_modification_consultation_and_deletion_are_each_journaled() throws Exception {
        String reponse = mvc.perform(post("/declarations").with(sara()).with(depuis("203.0.113.7"))
                .contentType(JSON).content("{\"type\":\"INITIALE\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(reponse, "$.id")).longValue();
        mvc.perform(patch("/declarations/" + id + "/brouillon").with(sara()).with(depuis("203.0.113.7"))
            .contentType(JSON).content("{\"observations\":\"détail très personnel\"}")).andExpect(status().isOk());
        String bien = mvc.perform(post("/declarations/" + id + "/biens-immobiliers").with(sara()).with(depuis("203.0.113.7"))
                .contentType(JSON).content("{\"adresse\":\"12 rue des Orangers, Rabat\",\"superficie\":120,"
                    + "\"valeur\":1500000,\"modeAcquisition\":\"ACHAT\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long bienId = ((Number) JsonPath.read(bien, "$.id")).longValue();
        mvc.perform(get("/declarations/" + id).with(sara()).with(depuis("203.0.113.7"))).andExpect(status().isOk());
        mvc.perform(delete("/declarations/" + id + "/biens-immobiliers/" + bienId).with(sara()).with(depuis("203.0.113.7")))
            .andExpect(status().isNoContent());

        List<JsonNode> j = journal();
        assertThat(j).extracting(e -> e.get("action").asText())
            .containsExactly("CREATION", "MODIFICATION", "CREATION", "CONSULTATION", "SUPPRESSION");
        assertThat(j).extracting(e -> e.get("resource").asText()).containsExactly(
            "/declarations", "/declarations/" + id + "/brouillon", "/declarations/" + id + "/biens-immobiliers",
            "/declarations/" + id, "/declarations/" + id + "/biens-immobiliers/" + bienId);
        assertThat(j).extracting(e -> e.get("outcome").asText()).containsExactly("201", "200", "201", "200", "204");
        assertThat(j).allSatisfy(e -> {
            assertThat(e.get("service").asText()).isEqualTo("declaration-service");
            assertThat(e.get("actor").asText()).isEqualTo("sara@test.ma");
            assertThat(e.get("actorRole").asText()).isEqualTo("DECLARANT");
            assertThat(e.get("sourceIp").asText()).isEqualTo("203.0.113.7");
            assertThat(e.get("occurredAt").asText()).isNotBlank();
        });
        assertThat(j.get(3).get("details").asText()).isEqualTo("GET /declarations/{id}");
    }

    @Test void the_journal_never_contains_business_content() throws Exception {
        String reponse = mvc.perform(post("/declarations").with(sara()).contentType(JSON).content("{\"type\":\"INITIALE\"}"))
            .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(reponse, "$.id")).longValue();
        mvc.perform(post("/declarations/" + id + "/biens-immobiliers").with(sara()).contentType(JSON)
            .content("{\"adresse\":\"12 rue des Orangers, Rabat\",\"superficie\":120,\"valeur\":1500000,\"modeAcquisition\":\"ACHAT\"}"));
        mvc.perform(get("/declarations/" + id + "/biens-immobiliers").with(sara()));

        assertThat(sortants.findAll()).isNotEmpty().allSatisfy(e ->
            assertThat(e.getContenu()).doesNotContain("Orangers").doesNotContain("1500000"));
    }

    @Test void refused_accesses_are_journaled_too() throws Exception {
        mvc.perform(get("/declarations").with(as("MAGISTRAT", "juge@test.ma")).with(depuis("198.51.100.4")))
            .andExpect(status().isForbidden());
        mvc.perform(get("/declarations/999").with(sara())).andExpect(status().isNotFound());

        List<JsonNode> j = journal();
        assertThat(j).hasSize(2);
        assertThat(j.get(0).get("actor").asText()).isEqualTo("juge@test.ma");
        assertThat(j.get(0).get("actorRole").asText()).isEqualTo("MAGISTRAT");
        assertThat(j.get(0).get("outcome").asText()).isEqualTo("403");
        assertThat(j.get(0).get("sourceIp").asText()).isEqualTo("198.51.100.4");
        assertThat(j.get(1).get("outcome").asText()).isEqualTo("404");
    }

    @Test void a_client_cannot_forge_its_ip_when_calling_from_outside() throws Exception {
        mvc.perform(get("/declarations").with(sara()).with(r -> {
            r.setRemoteAddr("203.0.113.50");                 // client externe, pas un proxy de confiance
            r.addHeader("X-Real-IP", "1.2.3.4");
            return r;
        })).andExpect(status().isOk());
        assertThat(journal().get(0).get("sourceIp").asText()).isEqualTo("203.0.113.50");
    }

    @Test void health_checks_are_not_journaled() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        assertThat(sortants.count()).isZero();
    }
}
