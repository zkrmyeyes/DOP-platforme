package ma.ensa.dop.assujettis;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.assujettis.repository.AssujettiRepository;
import ma.ensa.dop.assujettis.repository.ListeImportRepository;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.commons.parametres.ParametreLegalRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S73 - Délai de la déclaration initiale modifiable par l'administrateur, appliqué aux agents ajoutés ensuite. */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class ParametresLegauxTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final String INITIALE = "/assujettis/parametres-legaux/DELAI_DECLARATION_INITIALE";

    @Autowired MockMvc mvc;
    @Autowired AssujettiRepository assujettis;
    @Autowired ListeImportRepository imports;
    @Autowired ParametreLegalRepository parametres;
    @Autowired EvenementSortantRepository sortants;

    @BeforeEach void preparer() {
        assujettis.deleteAll();
        imports.deleteAll();
        parametres.deleteAll();
        sortants.deleteAll();
    }

    /** Les autres classes de test partagent le contexte et la base : délais remis à leur valeur légale. */
    @AfterEach void retablirLesDelaisLegaux() { parametres.deleteAll(); }

    private static RequestPostProcessor as(String role) {
        return jwt().jwt(j -> j.subject(role.toLowerCase() + "@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static String agent(String cin, String email) {
        return """
            {"cin":"%s","nom":"Alaoui","prenom":"Sara","email":"%s","fonction":"Directrice",
             "organisme":"Ministère","dateEntreeFonction":"2026-03-15","categorie":"FONCTIONNAIRE_ETAT",
             "ressort":"CRC_RABAT"}""".formatted(cin, email);
    }

    @Test void every_connected_user_reads_the_initial_declaration_delay() throws Exception {
        for (String role : List.of("DECLARANT", "MAGISTRAT", "AUTORITE_TUTELLE", "ADMIN")) {
            mvc.perform(get("/assujettis/parametres-legaux").with(as(role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].code").value("DELAI_DECLARATION_INITIALE"))
                .andExpect(jsonPath("$[0].valeur").value(3))
                .andExpect(jsonPath("$[0].unite").value("MOIS"))
                // S37 : rappel N jours avant l'échéance
                .andExpect(jsonPath("$[?(@.code=='DELAI_RAPPEL_ECHEANCE')].valeur").value(15))
                .andExpect(jsonPath("$[?(@.code=='DELAI_RAPPEL_ECHEANCE')].unite").value("JOURS"));
        }
    }

    @Test void a_changed_delay_applies_to_agents_added_afterwards_only() throws Exception {
        mvc.perform(post("/assujettis").with(as("AUTORITE_TUTELLE")).contentType(JSON).content(agent("AB100001", "avant@test.ma")))
            .andExpect(status().isCreated());

        mvc.perform(put(INITIALE).with(as("AUTORITE_TUTELLE")).contentType(JSON).content("{\"valeur\":4}"))
            .andExpect(status().isForbidden());
        mvc.perform(put(INITIALE).with(as("ADMIN")).contentType(JSON).content("{\"valeur\":4}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.valeur").value(4))
            .andExpect(jsonPath("$.defaut").value(3));

        mvc.perform(post("/assujettis").with(as("AUTORITE_TUTELLE")).contentType(JSON).content(agent("AB100002", "apres@test.ma")))
            .andExpect(status().isCreated());
        assertThat(assujettis.findByCin("AB100001").orElseThrow().getEcheanceDeclaration()).hasToString("2026-06-15");
        assertThat(assujettis.findByCin("AB100002").orElseThrow().getEcheanceDeclaration()).hasToString("2026-07-15");

        List<String> audit = sortants.findAll().stream()
            .filter(e -> e.getCleRoutage().equals("audit.assujettis-service"))
            .sorted(Comparator.comparing(EvenementSortant::getId)).map(EvenementSortant::getContenu)
            .filter(c -> JsonPath.<String>read(c, "$.action").equals("PARAMETRE_LEGAL")).toList();
        assertThat(audit).extracting(c -> JsonPath.<String>read(c, "$.outcome")).containsExactly("403", "200");
        assertThat(JsonPath.<String>read(audit.get(0), "$.actor")).isEqualTo("autorite_tutelle@test.ma");   // tentative refusée
        assertThat(JsonPath.<String>read(audit.get(1), "$.details"))
            .isEqualTo("PUT /assujettis/parametres-legaux/{code} : DELAI_DECLARATION_INITIALE : 3 -> 4 mois");
    }
}
