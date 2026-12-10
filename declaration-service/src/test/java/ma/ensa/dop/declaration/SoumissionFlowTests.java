package ma.ensa.dop.declaration;

import ma.ensa.dop.declaration.client.AssujettisClient;
import ma.ensa.dop.declaration.client.Habilitation;
import ma.ensa.dop.declaration.exception.ServiceIndisponibleException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.declaration.event.DeclarationSoumiseEvent;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S19 (soumission) et S20 (verrouillage après soumission) - tests d'intégration. */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
@RecordApplicationEvents
class SoumissionFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final String ATTESTATION = "{\"attestationSurLHonneur\":true}";
    private static final int ANNEE = LocalDate.now(ZoneId.of("Africa/Casablanca")).getYear();

    @Autowired MockMvc mvc;
    @Autowired DeclarationRepository declarations;
    @Autowired ApplicationEvents evenements;
    @Autowired EvenementSortantRepository sortants;
    @Autowired ObjectMapper json;

    @MockitoBean AssujettisClient assujettis;

    @BeforeEach void clean() { declarations.deleteAll(); sortants.deleteAll(); AgentHabilite.parDefaut(assujettis); }

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor sara() { return as("DECLARANT", "sara@test.ma"); }
    private static RequestPostProcessor omar() { return as("DECLARANT", "omar@test.ma"); }

    private long creer(String type) throws Exception {
        String json = mvc.perform(post("/declarations").with(sara()).contentType(JSON).content("{\"type\":\"" + type + "\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(json, "$.id")).longValue();
    }

    /** Brouillon prêt à être déposé : année de référence + un revenu. */
    private long creerComplete(String type) throws Exception {
        long id = creer(type);
        mvc.perform(patch("/declarations/" + id + "/brouillon").with(sara()).contentType(JSON)
            .content("{\"anneeReference\":" + ANNEE + "}")).andExpect(status().isOk());
        mvc.perform(post("/declarations/" + id + "/revenus").with(sara()).contentType(JSON)
            .content("{\"categorie\":\"TRAITEMENT_SALAIRE\",\"source\":\"Ministère\",\"montantAnnuel\":180000}"))
            .andExpect(status().isCreated());
        return id;
    }
    private static String soumission(long id) { return "/declarations/" + id + "/soumission"; }

    // ================= S19 : soumission =================

    @Test void a_complete_declaration_is_submitted_with_a_unique_deposit_number() throws Exception {
        long id = creerComplete("INITIALE");
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("SOUMISE"))
            .andExpect(jsonPath("$.soumiseLe").value(notNullValue()))
            .andExpect(jsonPath("$.numeroDepot").value(matchesPattern("DOP-" + ANNEE + "-\\d{6}")));

        mvc.perform(get("/declarations/" + id).with(sara()))
            .andExpect(jsonPath("$.statut").value("SOUMISE"))
            .andExpect(jsonPath("$.numeroDepot").value("DOP-%d-%06d".formatted(ANNEE, id)));
    }

    @Test void an_incomplete_declaration_is_refused_with_the_list_of_what_is_missing() throws Exception {
        long id = creer("INITIALE");
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.details.length()").value(2))
            .andExpect(jsonPath("$.details[0].champ").value("anneeReference"))
            .andExpect(jsonPath("$.details[1].champ").value("revenus"));
        mvc.perform(get("/declarations/" + id).with(sara())).andExpect(jsonPath("$.statut").value("BROUILLON"));
    }

    @Test void the_sworn_statement_is_mandatory() throws Exception {
        long id = creerComplete("INITIALE");
        for (String corps : new String[]{"{\"attestationSurLHonneur\":false}", "{}"})
            mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(corps))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/declarations/" + id).with(sara())).andExpect(jsonPath("$.statut").value("BROUILLON"));
    }

    @Test void a_stale_version_is_refused() throws Exception {
        long id = creerComplete("INITIALE");
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON)
                .content("{\"attestationSurLHonneur\":true,\"version\":999}"))
            .andExpect(status().isConflict());
    }

    @Test void the_submission_event_is_published_once_without_business_content() throws Exception {
        long id = creerComplete("INITIALE");
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION)).andExpect(status().isOk());
        List<DeclarationSoumiseEvent> publies = evenements.stream(DeclarationSoumiseEvent.class).toList();
        assertThat(publies).hasSize(1);
        assertThat(publies.get(0).declarationId()).isEqualTo(id);
        assertThat(publies.get(0).declarantEmail()).isEqualTo("sara@test.ma");
        assertThat(publies.get(0).numeroDepot()).startsWith("DOP-");
    }

    @Test void the_deposit_is_announced_to_other_services_through_the_outbox() throws Exception {
        long id = creerComplete("INITIALE");
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION)).andExpect(status().isOk());
        List<EvenementSortant> annonces = sortants.findAll().stream()
            .filter(e -> e.getCleRoutage().equals("declaration.soumise")).toList();
        assertThat(annonces).hasSize(1);
        JsonNode m = json.readTree(annonces.get(0).getContenu());
        assertThat(m.get("declarationId").asLong()).isEqualTo(id);
        assertThat(m.get("numeroDepot").asText()).isEqualTo("DOP-%d-%06d".formatted(ANNEE, id));
        assertThat(m.get("declarantEmail").asText()).isEqualTo("sara@test.ma");
        assertThat(m.get("type").asText()).isEqualTo("INITIALE");
        assertThat(m.get("anneeReference").asInt()).isEqualTo(ANNEE);
        assertThat(m.get("soumiseLe").asText()).isNotBlank();
        // Aucun contenu métier (revenus, biens...) ne quitte declaration-service.
        assertThat(annonces.get(0).getContenu()).doesNotContain("180000").doesNotContain("Ministère");
    }

    @Test void a_refused_deposit_announces_nothing() throws Exception {
        long id = creer("INITIALE");                                  // incomplet : refusé
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION))
            .andExpect(status().isUnprocessableEntity());
        assertThat(sortants.findAll()).noneMatch(e -> e.getCleRoutage().equals("declaration.soumise"));
    }

    // ================= S70 : seuls les agents d'une liste validée déposent =================

    @Test void an_agent_who_is_not_on_the_list_cannot_submit() throws Exception {
        long id = creerComplete("INITIALE");
        when(assujettis.verifier(any(), any())).thenReturn(new Habilitation(false, false, null, null));
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("ne figurez pas sur la liste")));
        mvc.perform(get("/declarations/" + id).with(sara())).andExpect(jsonPath("$.statut").value("BROUILLON"));
        assertThat(evenements.stream(DeclarationSoumiseEvent.class)).isEmpty();
    }

    @Test void an_agent_whose_list_is_not_validated_yet_keeps_a_draft() throws Exception {
        long id = creerComplete("INITIALE");
        when(assujettis.verifier(any(), any())).thenReturn(new Habilitation(true, false, "FONCTIONNAIRE_ETAT", "CRC_RABAT"));
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("pas encore validée")));
        mvc.perform(get("/declarations/" + id).with(sara())).andExpect(jsonPath("$.statut").value("BROUILLON"));
    }

    @Test void no_submission_when_the_list_cannot_be_checked() throws Exception {
        long id = creerComplete("INITIALE");
        when(assujettis.verifier(any(), any())).thenThrow(new ServiceIndisponibleException("injoignable"));
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION))
            .andExpect(status().isServiceUnavailable());
        mvc.perform(get("/declarations/" + id).with(sara())).andExpect(jsonPath("$.statut").value("BROUILLON"));
    }

    @Test void the_check_is_made_with_the_agent_own_token_and_ip() throws Exception {
        long id = creerComplete("INITIALE");
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION)
                .with(r -> { r.setRemoteAddr("172.18.0.20"); r.addHeader("X-Real-IP", "203.0.113.7"); return r; }))
            .andExpect(status().isOk());
        verify(assujettis).verifier("token", "203.0.113.7");    // "token" : valeur du JWT de test
    }

    @Test void category_and_jurisdiction_are_fixed_on_the_submitted_declaration() throws Exception {
        long id = creerComplete("INITIALE");
        when(assujettis.verifier(any(), any())).thenReturn(
            new Habilitation(true, true, "ELU_COLLECTIVITE_TERRITORIALE", "CRC_FES"));
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.categorieAssujetti").value("ELU_COLLECTIVITE_TERRITORIALE"))
            .andExpect(jsonPath("$.ressort").value("CRC_FES"));
        JsonNode annonce = json.readTree(sortants.findAll().stream()
            .filter(e -> e.getCleRoutage().equals("declaration.soumise")).findFirst().orElseThrow().getContenu());
        assertThat(annonce.get("ressort").asText()).isEqualTo("CRC_FES");
        assertThat(annonce.get("categorieAssujetti").asText()).isEqualTo("ELU_COLLECTIVITE_TERRITORIALE");
    }

    @Test void an_incomplete_declaration_is_refused_before_asking_assujettis_service() throws Exception {
        long id = creer("INITIALE");
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION))
            .andExpect(status().isUnprocessableEntity());
        verifyNoInteractions(assujettis);
    }

    // ================= S20 : verrouillage =================

    @Test void nothing_can_be_changed_after_submission() throws Exception {
        long id = creerComplete("INITIALE");
        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION)).andExpect(status().isOk());

        mvc.perform(patch("/declarations/" + id + "/brouillon").with(sara()).contentType(JSON)
            .content("{\"observations\":\"modif\"}")).andExpect(status().isConflict());
        mvc.perform(post("/declarations/" + id + "/revenus").with(sara()).contentType(JSON)
            .content("{\"categorie\":\"AUTRE\",\"source\":\"X\",\"montantAnnuel\":10}")).andExpect(status().isConflict());
        mvc.perform(post("/declarations/" + id + "/biens-immobiliers").with(sara()).contentType(JSON)
            .content("{\"adresse\":\"A\",\"superficie\":10,\"valeur\":10,\"modeAcquisition\":\"ACHAT\"}"))
            .andExpect(status().isConflict());
        mvc.perform(post("/declarations/" + id + "/biens-mobiliers").with(sara()).contentType(JSON)
            .content("{\"categorie\":\"AUTRE\",\"designation\":\"X\",\"valeurEstimee\":10}")).andExpect(status().isConflict());
        mvc.perform(post("/declarations/" + id + "/beneficiaires").with(sara()).contentType(JSON)
            .content("{\"lienParente\":\"CONJOINT\",\"nom\":\"A\",\"prenom\":\"B\",\"dateNaissance\":\"1980-01-01\"}"))
            .andExpect(status().isConflict());

        String revenus = mvc.perform(get("/declarations/" + id + "/revenus").with(sara()))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long revenuId = ((Number) JsonPath.read(revenus, "$.revenus[0].id")).longValue();
        mvc.perform(put("/declarations/" + id + "/revenus/" + revenuId).with(sara()).contentType(JSON)
            .content("{\"categorie\":\"AUTRE\",\"source\":\"X\",\"montantAnnuel\":1}")).andExpect(status().isConflict());
        mvc.perform(delete("/declarations/" + id + "/revenus/" + revenuId).with(sara())).andExpect(status().isConflict());

        mvc.perform(post(soumission(id)).with(sara()).contentType(JSON).content(ATTESTATION)).andExpect(status().isConflict());
    }

    @Test void only_a_renewal_can_update_a_submitted_initial_declaration() throws Exception {
        long premiere = creerComplete("INITIALE");
        mvc.perform(post(soumission(premiere)).with(sara()).contentType(JSON).content(ATTESTATION)).andExpect(status().isOk());

        long secondeInitiale = creerComplete("INITIALE");
        mvc.perform(post(soumission(secondeInitiale)).with(sara()).contentType(JSON).content(ATTESTATION))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("renouvellement")));

        long renouvellement = creerComplete("RENOUVELLEMENT");
        mvc.perform(post(soumission(renouvellement)).with(sara()).contentType(JSON).content(ATTESTATION))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("SOUMISE"));
    }

    // ================= Sécurité =================

    @Test void another_agent_cannot_submit_my_declaration() throws Exception {
        long id = creerComplete("INITIALE");
        mvc.perform(post(soumission(id)).with(omar()).contentType(JSON).content(ATTESTATION)).andExpect(status().isNotFound());
        mvc.perform(get("/declarations/" + id).with(sara())).andExpect(jsonPath("$.statut").value("BROUILLON"));
    }

    @Test void only_declarants_can_submit() throws Exception {
        long id = creerComplete("INITIALE");
        mvc.perform(post(soumission(id)).with(as("MAGISTRAT", "m@test.ma")).contentType(JSON).content(ATTESTATION))
            .andExpect(status().isForbidden());
        mvc.perform(post(soumission(id)).contentType(JSON).content(ATTESTATION)).andExpect(status().isUnauthorized());
    }
}
