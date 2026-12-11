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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S31 - Biens et revenus d'une déclaration déposée, lus par reconciliation-service (compte de service, HTTP Basic)
 * pour les recouper avec les administrations. Ni brouillon, ni bénéficiaires, ni accès pour un utilisateur.
 */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class RapprochementInterneTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final int ANNEE = LocalDate.now(ZoneId.of("Africa/Casablanca")).getYear();
    private static final String COMPTE = "reconciliation-service";
    private static final String MOT_DE_PASSE = "mot-de-passe-de-test-rapprochement";

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;
    @MockitoBean AssujettisClient assujettis;

    @BeforeEach void preparer() { declarations.deleteAll(); AgentHabilite.parDefaut(assujettis); }

    private static RequestPostProcessor sara() {
        return jwt().jwt(j -> j.subject("sara@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_DECLARANT"));
    }

    private long brouillon() throws Exception {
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
        mvc.perform(post("/declarations/" + id + "/biens-mobiliers").with(sara()).contentType(JSON)
            .content("{\"categorie\":\"VEHICULE\",\"designation\":\"Dacia Logan 12345-A-6\",\"valeurEstimee\":90000}"))
            .andExpect(status().isCreated());
        mvc.perform(post("/declarations/" + id + "/beneficiaires").with(sara()).contentType(JSON)
            .content("{\"lienParente\":\"CONJOINT\",\"nom\":\"Alaoui\",\"prenom\":\"Omar\",\"dateNaissance\":\"1980-05-01\"}"))
            .andExpect(status().isCreated());
        return id;
    }

    @Test void the_reconciliation_service_reads_assets_and_income_of_a_submitted_declaration() throws Exception {
        long id = brouillon();
        mvc.perform(post("/declarations/" + id + "/soumission").with(sara()).contentType(JSON)
            .content("{\"attestationSurLHonneur\":true}")).andExpect(status().isOk());

        mvc.perform(get("/interne/declarations/" + id + "/rapprochement").with(httpBasic(COMPTE, MOT_DE_PASSE)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.declarationId").value(id))
            .andExpect(jsonPath("$.numeroDepot").isNotEmpty())
            .andExpect(jsonPath("$.declarantEmail").value("sara@test.ma"))
            .andExpect(jsonPath("$.ressort").value("CRC_RABAT"))
            .andExpect(jsonPath("$.type").value("INITIALE"))
            .andExpect(jsonPath("$.biensImmobiliers[0].adresse").value("12 rue des Orangers, Rabat"))   // déchiffrée
            .andExpect(jsonPath("$.biensImmobiliers[0].superficie").value(95))
            .andExpect(jsonPath("$.biensMobiliers[0].categorie").value("VEHICULE"))
            .andExpect(jsonPath("$.biensMobiliers[0].designation").value("Dacia Logan 12345-A-6"))
            .andExpect(jsonPath("$.anneeRevenus").value(ANNEE - 1))
            .andExpect(jsonPath("$.revenus[0].categorie").value("TRAITEMENT_SALAIRE"))
            .andExpect(jsonPath("$.revenus[0].montantAnnuel").value(180000))
            .andExpect(jsonPath("$.revenus[0].source").doesNotExist())
            .andExpect(jsonPath("$.beneficiaires").doesNotExist());
    }

    @Test void a_draft_or_an_unknown_declaration_is_not_found() throws Exception {
        long id = brouillon();
        mvc.perform(get("/interne/declarations/" + id + "/rapprochement").with(httpBasic(COMPTE, MOT_DE_PASSE)))
            .andExpect(status().isNotFound());
        mvc.perform(get("/interne/declarations/999999/rapprochement").with(httpBasic(COMPTE, MOT_DE_PASSE)))
            .andExpect(status().isNotFound());
    }

    @Test void a_wrong_password_is_refused_and_the_service_account_opens_no_user_endpoint() throws Exception {
        mvc.perform(get("/interne/declarations/1/rapprochement").with(httpBasic(COMPTE, "mauvais-mot-de-passe-0123")))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/declarations").with(httpBasic(COMPTE, MOT_DE_PASSE)))
            .andExpect(status().isUnauthorized());
    }
}
