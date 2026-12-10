package ma.ensa.dop.declaration;

import ma.ensa.dop.declaration.client.AssujettisClient;
import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasKey;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S21 - Historique chronologique des déclarations de l'agent, statut visible. */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class HistoriqueFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final int ANNEE = LocalDate.now(ZoneId.of("Africa/Casablanca")).getYear();

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;

    @MockitoBean AssujettisClient assujettis;

    @BeforeEach void clean() { declarations.deleteAll(); AgentHabilite.parDefaut(assujettis); }

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor sara() { return as("DECLARANT", "sara@test.ma"); }
    private static RequestPostProcessor omar() { return as("DECLARANT", "omar@test.ma"); }

    private long creer(RequestPostProcessor qui, String type) throws Exception {
        String json = mvc.perform(post("/declarations").with(qui).contentType(JSON).content("{\"type\":\"" + type + "\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    private void completerEtSoumettre(long id) throws Exception {
        mvc.perform(patch("/declarations/" + id + "/brouillon").with(sara()).contentType(JSON)
            .content("{\"anneeReference\":" + ANNEE + ",\"observations\":\"note privée\"}")).andExpect(status().isOk());
        mvc.perform(post("/declarations/" + id + "/revenus").with(sara()).contentType(JSON)
            .content("{\"categorie\":\"TRAITEMENT_SALAIRE\",\"source\":\"Ministère\",\"montantAnnuel\":180000}"))
            .andExpect(status().isCreated());
        mvc.perform(post("/declarations/" + id + "/soumission").with(sara()).contentType(JSON)
            .content("{\"attestationSurLHonneur\":true}")).andExpect(status().isOk());
    }

    @Test void history_lists_my_declarations_most_recent_first_with_their_status() throws Exception {
        long initiale = creer(sara(), "INITIALE");
        completerEtSoumettre(initiale);
        long renouvellement = creer(sara(), "RENOUVELLEMENT");     // brouillon créé après le dépôt

        mvc.perform(get("/declarations/historique").with(sara()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[0].id").value(renouvellement))
            .andExpect(jsonPath("$[0].statut").value("BROUILLON"))
            .andExpect(jsonPath("$[0].libelleStatut").value("Brouillon"))
            .andExpect(jsonPath("$[0].numeroDepot").doesNotExist())
            .andExpect(jsonPath("$[1].id").value(initiale))
            .andExpect(jsonPath("$[1].type").value("INITIALE"))
            .andExpect(jsonPath("$[1].statut").value("SOUMISE"))
            .andExpect(jsonPath("$[1].libelleStatut").value("Soumise"))
            .andExpect(jsonPath("$[1].anneeReference").value(ANNEE))
            .andExpect(jsonPath("$[1].numeroDepot", matchesPattern("DOP-\\d{4}-\\d{6}")))
            .andExpect(jsonPath("$[1].soumiseLe").exists())
            .andExpect(jsonPath("$[1].date").exists());
    }

    @Test void history_can_be_read_oldest_first() throws Exception {
        long premiere = creer(sara(), "INITIALE");
        long seconde = creer(sara(), "CESSATION");
        mvc.perform(get("/declarations/historique").param("ordre", "asc").with(sara()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(premiere))
            .andExpect(jsonPath("$[1].id").value(seconde));
    }

    @Test void history_contains_no_patrimonial_content() throws Exception {
        long id = creer(sara(), "INITIALE");
        completerEtSoumettre(id);
        mvc.perform(get("/declarations/historique").with(sara()))
            .andExpect(jsonPath("$[0]", not(hasKey("observations"))));
    }

    @Test void history_only_shows_my_own_declarations() throws Exception {
        creer(sara(), "INITIALE");
        mvc.perform(get("/declarations/historique").with(omar()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test void invalid_order_is_rejected() throws Exception {
        mvc.perform(get("/declarations/historique").param("ordre", "hasard").with(sara()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details[0].champ").value("ordre"));
    }

    @Test void history_is_reserved_to_declarants() throws Exception {
        mvc.perform(get("/declarations/historique").with(as("MAGISTRAT", "juge@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get("/declarations/historique").with(as("ADMIN", "admin@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get("/declarations/historique")).andExpect(status().isUnauthorized());
    }
}
