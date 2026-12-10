package ma.ensa.dop.declaration;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S53 - Les données sensibles sont chiffrées dans la base, mais l'API les rend en clair au propriétaire. */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class ChiffrementAuReposTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void clean() { declarations.deleteAll(); }

    private static RequestPostProcessor sara() {
        return jwt().jwt(j -> j.subject("sara@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_DECLARANT"));
    }

    private long creerDeclaration() throws Exception {
        String json = mvc.perform(post("/declarations").with(sara()).contentType(JSON).content("{\"type\":\"INITIALE\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    @Test void property_address_and_value_are_encrypted_in_the_database() throws Exception {
        long decl = creerDeclaration();
        mvc.perform(post("/declarations/" + decl + "/biens-immobiliers").with(sara()).contentType(JSON)
                .content("{\"adresse\":\"12 rue des Orangers, Marrakech\",\"superficie\":120.5,"
                         + "\"valeur\":1500000.50,\"modeAcquisition\":\"ACHAT\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.adresse").value("12 rue des Orangers, Marrakech"))
            .andExpect(jsonPath("$.valeur").value(1500000.50));

        Map<String, Object> ligne = jdbc.queryForMap("SELECT adresse, valeur FROM biens_immobiliers");
        assertThat(ligne.get("ADRESSE").toString()).startsWith("v1:").doesNotContain("Orangers");
        assertThat(ligne.get("VALEUR").toString()).startsWith("v1:").doesNotContain("1500000");

        mvc.perform(get("/declarations/" + decl + "/biens-immobiliers").with(sara()))
            .andExpect(jsonPath("$[0].adresse").value("12 rue des Orangers, Marrakech"))
            .andExpect(jsonPath("$[0].valeur").value(1500000.50));
    }

    @Test void declaration_observations_are_encrypted_in_the_database() throws Exception {
        long decl = creerDeclaration();
        mvc.perform(patch("/declarations/" + decl + "/brouillon").with(sara()).contentType(JSON)
                .content("{\"observations\":\"Compte bancaire à Paris\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.observations").value("Compte bancaire à Paris"));

        String stocke = jdbc.queryForObject("SELECT observations FROM declarations WHERE id = ?", String.class, decl);
        assertThat(stocke).startsWith("v1:").doesNotContain("Paris");
    }

    @Test void income_source_and_amount_are_encrypted_in_the_database() throws Exception {
        long decl = creerDeclaration();
        mvc.perform(post("/declarations/" + decl + "/revenus").with(sara()).contentType(JSON)
                .content("{\"categorie\":\"REVENU_FONCIER\",\"source\":\"Loyer appartement Rabat\",\"montantAnnuel\":36000.50}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.source").value("Loyer appartement Rabat"))
            .andExpect(jsonPath("$.montantAnnuel").value(36000.50));

        Map<String, Object> ligne = jdbc.queryForMap("SELECT source, montant_annuel FROM revenus");
        assertThat(ligne.get("SOURCE").toString()).startsWith("v1:").doesNotContain("Rabat");
        assertThat(ligne.get("MONTANT_ANNUEL").toString()).startsWith("v1:").doesNotContain("36000");

        mvc.perform(get("/declarations/" + decl + "/revenus").with(sara()))
            .andExpect(jsonPath("$.revenus[0].source").value("Loyer appartement Rabat"))
            .andExpect(jsonPath("$.total").value(36000.50));
    }
}
