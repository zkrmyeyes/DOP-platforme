package ma.ensa.dop.declaration;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.declaration.client.AssujettisClient;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S26 - Vue détaillée d'une déclaration déposée pour le magistrat de la juridiction compétente (ABAC sur le ressort).
 * La déclaration de Sara est déposée par un agent de la Cour régionale de Rabat (AgentHabilite.VALIDE).
 */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class ExamenFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final int ANNEE = LocalDate.now(ZoneId.of("Africa/Casablanca")).getYear();

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean AssujettisClient assujettis;

    @BeforeEach void preparer() { declarations.deleteAll(); AgentHabilite.parDefaut(assujettis); }

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor sara() { return as("DECLARANT", "sara@test.ma"); }
    private static RequestPostProcessor magistrat(String ressort) {
        return jwt().jwt(j -> {
            j.subject("juge@test.ma");
            if (ressort != null) j.claim("ressort", ressort);
        }).authorities(new SimpleGrantedAuthority("ROLE_MAGISTRAT"));
    }

    private long brouillonComplet() throws Exception {
        String json = mvc.perform(post("/declarations").with(sara()).contentType(JSON).content("{\"type\":\"INITIALE\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(json, "$.id")).longValue();
        mvc.perform(patch("/declarations/" + id + "/brouillon").with(sara()).contentType(JSON)
            .content("{\"anneeReference\":" + ANNEE + "}")).andExpect(status().isOk());
        mvc.perform(post("/declarations/" + id + "/revenus").with(sara()).contentType(JSON)
            .content("{\"categorie\":\"TRAITEMENT_SALAIRE\",\"source\":\"Ministère\",\"montantAnnuel\":180000}"))
            .andExpect(status().isCreated());
        mvc.perform(post("/declarations/" + id + "/biens-immobiliers").with(sara()).contentType(JSON)
            .content("{\"adresse\":\"12 rue des Orangers, Rabat\",\"superficie\":95,\"valeur\":1200000,\"modeAcquisition\":\"ACHAT\"}"))
            .andExpect(status().isCreated());
        return id;
    }

    private long deposee() throws Exception {
        long id = brouillonComplet();
        mvc.perform(post("/declarations/" + id + "/soumission").with(sara()).contentType(JSON)
            .content("{\"attestationSurLHonneur\":true}")).andExpect(status().isOk());
        return id;
    }

    @Test void the_magistrate_of_the_jurisdiction_sees_the_whole_submitted_declaration() throws Exception {
        long id = deposee();
        mvc.perform(get("/declarations/examen/" + id).with(magistrat("CRC_RABAT")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.declaration.id").value(id))
            .andExpect(jsonPath("$.declaration.statut").value("SOUMISE"))
            .andExpect(jsonPath("$.declaration.ressort").value("CRC_RABAT"))
            .andExpect(jsonPath("$.declaration.categorieAssujetti").value("FONCTIONNAIRE_ETAT"))
            .andExpect(jsonPath("$.declarantEmail").value("sara@test.ma"))
            .andExpect(jsonPath("$.revenus.revenus[0].source").value("Ministère"))      // déchiffré pour le magistrat
            .andExpect(jsonPath("$.revenus.total").value(180000))
            .andExpect(jsonPath("$.biensImmobiliers[0].adresse").value("12 rue des Orangers, Rabat"))
            .andExpect(jsonPath("$.biensMobiliers.biens").isEmpty())
            .andExpect(jsonPath("$.beneficiaires").isEmpty());
    }

    @Test void another_jurisdiction_gets_404_and_learns_nothing() throws Exception {
        long id = deposee();
        mvc.perform(get("/declarations/examen/" + id).with(magistrat("CRC_FES")))
            .andExpect(status().isNotFound());
        mvc.perform(get("/declarations/examen/" + id).with(magistrat("COUR_DES_COMPTES")))
            .andExpect(status().isNotFound());
        mvc.perform(get("/declarations/examen/999999").with(magistrat("CRC_RABAT")))
            .andExpect(status().isNotFound());
    }

    @Test void a_draft_is_never_visible_to_a_magistrate() throws Exception {
        long id = brouillonComplet();
        // Même si un ressort était déjà renseigné en base, un brouillon reste privé.
        jdbc.update("update declarations set ressort = 'CRC_RABAT' where id = ?", id);
        mvc.perform(get("/declarations/examen/" + id).with(magistrat("CRC_RABAT")))
            .andExpect(status().isNotFound());
    }

    @Test void a_magistrate_without_jurisdiction_is_refused_with_an_explanation() throws Exception {
        long id = deposee();
        String corps = mvc.perform(get("/declarations/examen/" + id).with(magistrat(null)))
            .andExpect(status().isForbidden()).andReturn().getResponse().getContentAsString();
        assertThat(corps).contains("Aucun ressort");
    }

    @Test void only_magistrates_reach_the_examination_view() throws Exception {
        long id = deposee();
        mvc.perform(get("/declarations/examen/" + id).with(sara())).andExpect(status().isForbidden());
        mvc.perform(get("/declarations/examen/" + id).with(as("ADMIN", "admin@test.ma"))).andExpect(status().isForbidden());
        mvc.perform(get("/declarations/examen/" + id).with(as("AUTORITE_TUTELLE", "tutelle@test.ma")))
            .andExpect(status().isForbidden());
        mvc.perform(get("/declarations/examen/" + id)).andExpect(status().isUnauthorized());
    }

    @Test void the_examination_view_is_read_only() throws Exception {
        long id = deposee();
        mvc.perform(patch("/declarations/" + id + "/brouillon").with(magistrat("CRC_RABAT")).contentType(JSON)
            .content("{\"observations\":\"x\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/declarations/examen/" + id).with(magistrat("CRC_RABAT")))
            .andExpect(status().isMethodNotAllowed());
    }
}
