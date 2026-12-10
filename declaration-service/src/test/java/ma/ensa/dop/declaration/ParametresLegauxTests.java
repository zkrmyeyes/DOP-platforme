package ma.ensa.dop.declaration;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.commons.parametres.ParametreLegalRepository;
import ma.ensa.dop.declaration.client.AssujettisClient;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.junit.jupiter.api.AfterEach;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S73 - Délai de dépôt après cessation modifiable par l'administrateur, appliqué aux échéances suivantes, audité. */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class ParametresLegauxTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final String CESSATION = "/declarations/parametres-legaux/DELAI_DEPOT_CESSATION";
    private static final LocalDate AUJOURDHUI = LocalDate.now(ZoneId.of("Africa/Casablanca"));

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;
    @Autowired ParametreLegalRepository parametres;
    @Autowired EvenementSortantRepository sortants;

    @MockitoBean AssujettisClient assujettis;

    @BeforeEach void preparer() {
        declarations.deleteAll();
        parametres.deleteAll();
        sortants.deleteAll();
        AgentHabilite.parDefaut(assujettis);
    }

    /** Les autres classes de test partagent le contexte et la base : délais remis à leur valeur légale. */
    @AfterEach void retablirLesDelaisLegaux() { parametres.deleteAll(); }

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor admin() { return as("ADMIN", "admin@test.ma"); }

    @Test void the_cessation_delay_is_readable_by_connected_users_with_its_legal_default() throws Exception {
        for (String role : List.of("DECLARANT", "MAGISTRAT", "AUTORITE_TUTELLE", "ADMIN")) {
            mvc.perform(get("/declarations/parametres-legaux").with(as(role, "x@test.ma")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].code").value("DELAI_DEPOT_CESSATION"))
                .andExpect(jsonPath("$[0].valeur").value(2))
                .andExpect(jsonPath("$[0].unite").value("MOIS"))
                .andExpect(jsonPath("$[0].min").value(0))
                .andExpect(jsonPath("$[0].max").value(12))
                // S37 : rappel N jours avant l'échéance de cessation
                .andExpect(jsonPath("$[?(@.code=='DELAI_RAPPEL_ECHEANCE')].valeur").value(15))
                .andExpect(jsonPath("$[?(@.code=='DELAI_RAPPEL_ECHEANCE')].unite").value("JOURS"));
        }
        mvc.perform(get("/declarations/parametres-legaux")).andExpect(status().isUnauthorized());
    }

    @Test void only_an_administrator_changes_it_and_new_cessations_use_the_new_delay() throws Exception {
        LocalDate fin = AUJOURDHUI.minusDays(10);
        mvc.perform(put(CESSATION).with(as("DECLARANT", "sara@test.ma")).contentType(JSON).content("{\"valeur\":6}"))
            .andExpect(status().isForbidden());
        mvc.perform(put(CESSATION).with(admin()).contentType(JSON).content("{\"valeur\":13}"))
            .andExpect(status().isBadRequest());

        mvc.perform(put(CESSATION).with(admin()).contentType(JSON).content("{\"valeur\":3}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.valeur").value(3))
            .andExpect(jsonPath("$.defaut").value(2))
            .andExpect(jsonPath("$.modifie").value(true));

        mvc.perform(post("/declarations").with(as("DECLARANT", "sara@test.ma")).contentType(JSON)
                .content("{\"type\":\"CESSATION\",\"dateCessation\":\"" + fin + "\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.echeanceDepot").value(fin.plusMonths(3).toString()));
    }

    @Test void the_change_is_traced_in_the_audit() throws Exception {
        mvc.perform(put(CESSATION).with(admin()).contentType(JSON).content("{\"valeur\":3}")).andExpect(status().isOk());

        List<EvenementSortant> audit = sortants.findAll().stream()
            .filter(e -> e.getCleRoutage().equals("audit.declaration-service"))
            .filter(e -> JsonPath.<String>read(e.getContenu(), "$.action").equals("PARAMETRE_LEGAL")).toList();
        assertThat(audit).hasSize(1);
        assertThat(JsonPath.<String>read(audit.get(0).getContenu(), "$.actor")).isEqualTo("admin@test.ma");
        assertThat(JsonPath.<String>read(audit.get(0).getContenu(), "$.details"))
            .isEqualTo("PUT /declarations/parametres-legaux/{code} : DELAI_DEPOT_CESSATION : 2 -> 3 mois");
    }
}
