package ma.ensa.dop.workflow;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.workflow.amqp.ConsommateurDepots;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.EtapeDossierRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S25 (dossier ouvert à la réception du dépôt, affecté au ressort de l'agent), S26 (examen) et S30 (clôture),
 * avec le contrôle d'accès des magistrats par ressort (ABAC).
 */
@SpringBootTest
@AutoConfigureMockMvc
class DossiersFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;

    @Autowired MockMvc mvc;
    @Autowired ConsommateurDepots consommateur;
    @Autowired DossierRepository dossiers;
    @Autowired EtapeDossierRepository etapes;
    @Autowired EvenementSortantRepository sortants;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void preparer() {
        etapes.deleteAll();
        dossiers.deleteAll();
        sortants.deleteAll();
    }

    // ---------- outils ----------

    private static String annonce(long declarationId, String ressort) {
        return """
            {"declarationId":%d,"numeroDepot":"DOP-2026-%06d","declarantEmail":"Sara@Test.ma",
             "type":"INITIALE","anneeReference":2026,"soumiseLe":"2026-12-10T09:59:58Z",
             "categorieAssujetti":"FONCTIONNAIRE_ETAT","ressort":%s}"""
            .formatted(declarationId, declarationId, ressort == null ? "null" : "\"" + ressort + "\"");
    }

    private static Message message(String json) {
        return MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8)).setMessageId("evt-" + json.hashCode()).build();
    }

    private long recevoir(long declarationId, String ressort) {
        consommateur.recevoir(message(annonce(declarationId, ressort)));
        return dossiers.findByDeclarationId(declarationId).orElseThrow().getId();
    }

    private static RequestPostProcessor magistrat(String ressort) {
        return jwt().jwt(j -> {
            j.subject("Juge@Test.ma");
            if (ressort != null) j.claim("ressort", ressort);
        }).authorities(new SimpleGrantedAuthority("ROLE_MAGISTRAT"));
    }
    private static RequestPostProcessor rabat() { return magistrat("CRC_RABAT"); }
    private static RequestPostProcessor as(String role) {
        return jwt().jwt(j -> j.subject("x@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private String cloture(String motif) { return "{\"motif\":\"" + motif + "\"}"; }

    // ---------- S25 : ouverture automatique et affectation ----------

    @Test void a_deposit_opens_an_open_case_assigned_to_the_agents_jurisdiction() throws Exception {
        long id = recevoir(43, "CRC_RABAT");

        mvc.perform(get("/dossiers/" + id).with(rabat()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.declarationId").value(43))
            .andExpect(jsonPath("$.numeroDepot").value("DOP-2026-000043"))
            .andExpect(jsonPath("$.declarantEmail").value("sara@test.ma"))
            .andExpect(jsonPath("$.categorieAssujetti").value("FONCTIONNAIRE_ETAT"))
            .andExpect(jsonPath("$.ressort").value("CRC_RABAT"))
            .andExpect(jsonPath("$.libelleRessort").value("Cour régionale des comptes de Rabat"))
            .andExpect(jsonPath("$.statut").value("OUVERT"))
            .andExpect(jsonPath("$.libelleStatut").value("Ouvert"))
            .andExpect(jsonPath("$.ouvertLe").value(notNullValue()));

        mvc.perform(get("/dossiers/" + id + "/historique").with(rabat()))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].nouveauStatut").value("OUVERT"))
            .andExpect(jsonPath("$[0].acteur").value("systeme"));
    }

    @Test void a_deposit_announced_twice_opens_a_single_case() {
        long premier = recevoir(43, "CRC_RABAT");
        long second = recevoir(43, "CRC_RABAT");
        assertThat(second).isEqualTo(premier);
        assertThat(dossiers.count()).isEqualTo(1);
        assertThat(etapes.count()).isEqualTo(1);
    }

    @Test void an_invalid_or_unassignable_announcement_goes_to_the_dead_letter_queue() {
        assertThatThrownBy(() -> consommateur.recevoir(message(annonce(44, null))))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consommateur.recevoir(message(annonce(44, "CRC_ATLANTIDE"))))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consommateur.recevoir(message("pas du JSON")))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consommateur.recevoir(message("null")))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consommateur.recevoir(message(annonce(44, "CRC_RABAT").replace("DOP-2026-000044", "X"))))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(dossiers.count()).isZero();
    }

    // ---------- ABAC : chaque magistrat ne voit que son ressort ----------

    @Test void a_magistrate_only_lists_the_cases_of_his_jurisdiction() throws Exception {
        recevoir(43, "CRC_RABAT");
        recevoir(44, "CRC_FES");
        recevoir(45, "CRC_RABAT");

        mvc.perform(get("/dossiers").with(rabat()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(2))
            .andExpect(jsonPath("$.dossiers.length()").value(2))
            .andExpect(jsonPath("$.dossiers[0].declarationId").value(45))     // le plus récent d'abord
            .andExpect(jsonPath("$.dossiers[1].declarationId").value(43));
        mvc.perform(get("/dossiers").with(magistrat("CRC_FES")))
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.dossiers[0].declarationId").value(44));
        mvc.perform(get("/dossiers").with(magistrat("COUR_DES_COMPTES")))
            .andExpect(jsonPath("$.total").value(0));
    }

    @Test void another_jurisdictions_case_answers_404_everywhere() throws Exception {
        long fes = recevoir(44, "CRC_FES");
        mvc.perform(get("/dossiers/" + fes).with(rabat())).andExpect(status().isNotFound());
        mvc.perform(get("/dossiers/" + fes + "/historique").with(rabat())).andExpect(status().isNotFound());
        mvc.perform(post("/dossiers/" + fes + "/examen").with(rabat())).andExpect(status().isNotFound());
        mvc.perform(post("/dossiers/" + fes + "/cloture").with(rabat()).contentType(JSON).content(cloture("Conforme")))
            .andExpect(status().isNotFound());
        mvc.perform(get("/dossiers/999999").with(rabat())).andExpect(status().isNotFound());
        assertThat(dossiers.findById(fes).orElseThrow().getStatut().name()).isEqualTo("OUVERT");
    }

    @Test void a_magistrate_without_jurisdiction_is_told_why() throws Exception {
        String corps = mvc.perform(get("/dossiers").with(magistrat(null)))
            .andExpect(status().isForbidden()).andReturn().getResponse().getContentAsString();
        assertThat(corps).contains("Aucun ressort");
        mvc.perform(get("/dossiers").with(magistrat("INCONNU"))).andExpect(status().isForbidden());
    }

    @Test void only_magistrates_reach_the_case_files() throws Exception {
        long id = recevoir(43, "CRC_RABAT");
        for (String role : List.of("DECLARANT", "ADMIN", "AUTORITE_TUTELLE")) {
            mvc.perform(get("/dossiers").with(as(role))).andExpect(status().isForbidden());
            mvc.perform(get("/dossiers/" + id).with(as(role))).andExpect(status().isForbidden());
            mvc.perform(post("/dossiers/" + id + "/examen").with(as(role))).andExpect(status().isForbidden());
            mvc.perform(post("/dossiers/" + id + "/cloture").with(as(role)).contentType(JSON).content(cloture("Conforme")))
                .andExpect(status().isForbidden());
        }
        mvc.perform(get("/dossiers")).andExpect(status().isUnauthorized());
        assertThat(dossiers.findById(id).orElseThrow().getStatut().name()).isEqualTo("OUVERT");
    }

    @Test void list_filters_and_page_bounds_are_checked() throws Exception {
        long id = recevoir(43, "CRC_RABAT");
        recevoir(45, "CRC_RABAT");
        mvc.perform(post("/dossiers/" + id + "/examen").with(rabat())).andExpect(status().isOk());

        mvc.perform(get("/dossiers").param("statut", "EN_EXAMEN").with(rabat()))
            .andExpect(jsonPath("$.total").value(1))
            .andExpect(jsonPath("$.dossiers[0].id").value(id));
        mvc.perform(get("/dossiers").param("taille", "1").param("page", "1").with(rabat()))
            .andExpect(jsonPath("$.total").value(2))
            .andExpect(jsonPath("$.dossiers.length()").value(1))
            .andExpect(jsonPath("$.dossiers[0].id").value(id));
        mvc.perform(get("/dossiers").param("taille", "0").with(rabat())).andExpect(status().isBadRequest());
        mvc.perform(get("/dossiers").param("taille", "101").with(rabat())).andExpect(status().isBadRequest());
        mvc.perform(get("/dossiers").param("page", "-1").with(rabat())).andExpect(status().isBadRequest());
        mvc.perform(get("/dossiers").param("statut", "ARCHIVE").with(rabat()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.valeursAcceptees[0]").value("OUVERT"));
    }

    // ---------- S26 : examen ----------

    @Test void opening_the_examination_moves_the_case_to_under_examination() throws Exception {
        long id = recevoir(43, "CRC_RABAT");
        mvc.perform(post("/dossiers/" + id + "/examen").with(rabat()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("EN_EXAMEN"))
            .andExpect(jsonPath("$.libelleStatut").value("En examen"))
            .andExpect(jsonPath("$.examinateur").value("juge@test.ma"))
            .andExpect(jsonPath("$.examenDebuteLe").value(notNullValue()));

        mvc.perform(post("/dossiers/" + id + "/examen").with(rabat()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.statut").value("EN_EXAMEN"));
    }

    // ---------- S30 : clôture ----------

    @Test void only_a_case_under_examination_can_be_closed() throws Exception {
        long id = recevoir(43, "CRC_RABAT");
        mvc.perform(post("/dossiers/" + id + "/cloture").with(rabat()).contentType(JSON).content(cloture("Conforme")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Seul un dossier en examen peut être clôturé"));
    }

    @Test void a_closed_case_can_no_longer_be_modified_and_its_history_is_kept() throws Exception {
        long id = recevoir(43, "CRC_RABAT");
        mvc.perform(post("/dossiers/" + id + "/examen").with(rabat())).andExpect(status().isOk());
        mvc.perform(post("/dossiers/" + id + "/cloture").with(rabat()).contentType(JSON)
                .content(cloture("Déclaration conforme, aucune observation")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("CLOTURE"))
            .andExpect(jsonPath("$.libelleStatut").value("Clôturé"))
            .andExpect(jsonPath("$.cloturePar").value("juge@test.ma"))
            .andExpect(jsonPath("$.clotureLe").value(notNullValue()))
            .andExpect(jsonPath("$.motifCloture").value("Déclaration conforme, aucune observation"));

        mvc.perform(post("/dossiers/" + id + "/cloture").with(rabat()).contentType(JSON).content(cloture("Encore")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Dossier clôturé : aucune modification n'est possible"));
        mvc.perform(post("/dossiers/" + id + "/examen").with(rabat()))
            .andExpect(status().isConflict());

        mvc.perform(get("/dossiers/" + id + "/historique").with(rabat()))
            .andExpect(jsonPath("$.length()").value(3))
            .andExpect(jsonPath("$[0].nouveauStatut").value("OUVERT"))
            .andExpect(jsonPath("$[1].ancienStatut").value("OUVERT"))
            .andExpect(jsonPath("$[1].nouveauStatut").value("EN_EXAMEN"))
            .andExpect(jsonPath("$[1].acteur").value("juge@test.ma"))
            .andExpect(jsonPath("$[2].ancienStatut").value("EN_EXAMEN"))
            .andExpect(jsonPath("$[2].nouveauStatut").value("CLOTURE"))
            .andExpect(jsonPath("$[2].libelle").value("Dossier clôturé"));
    }

    @Test void the_closing_conclusion_is_encrypted_at_rest() throws Exception {
        long id = recevoir(43, "CRC_RABAT");
        mvc.perform(post("/dossiers/" + id + "/examen").with(rabat())).andExpect(status().isOk());
        mvc.perform(post("/dossiers/" + id + "/cloture").with(rabat()).contentType(JSON).content(cloture("Écart levé")))
            .andExpect(status().isOk());
        String stocke = jdbc.queryForObject("select motif_cloture from dossiers where id = ?", String.class, id);
        assertThat(stocke).startsWith("v1:").doesNotContain("Écart");
    }

    @Test void the_closing_conclusion_is_validated() throws Exception {
        long id = recevoir(43, "CRC_RABAT");
        mvc.perform(post("/dossiers/" + id + "/examen").with(rabat())).andExpect(status().isOk());
        mvc.perform(post("/dossiers/" + id + "/cloture").with(rabat()).contentType(JSON).content(cloture("  ")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details.motif").value(notNullValue()));
        mvc.perform(post("/dossiers/" + id + "/cloture").with(rabat()).contentType(JSON).content(cloture("x".repeat(1001))))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/dossiers/" + id + "/cloture").with(rabat()).contentType(JSON).content("{"))
            .andExpect(status().isBadRequest());
        assertThat(dossiers.findById(id).orElseThrow().getStatut().name()).isEqualTo("EN_EXAMEN");
    }

    // ---------- S67 : journal des accès ----------

    @Test void every_action_on_a_case_is_logged_with_its_author_and_ip() throws Exception {
        long id = recevoir(43, "CRC_RABAT");
        mvc.perform(post("/dossiers/" + id + "/examen").with(rabat()).with(r -> { r.setRemoteAddr("10.0.0.5"); r.addHeader("X-Real-IP", "203.0.113.7"); return r; }))
            .andExpect(status().isOk());

        List<String> journal = sortants.findAll().stream()
            .filter(e -> e.getCleRoutage().equals("audit.workflow-service"))
            .map(EvenementSortant::getContenu).toList();
        assertThat(journal).anySatisfy(contenu -> {
            assertThat(JsonPath.<String>read(contenu, "$.action")).isEqualTo("EXAMEN");
            assertThat(JsonPath.<String>read(contenu, "$.actor")).isEqualTo("Juge@Test.ma");
            assertThat(JsonPath.<String>read(contenu, "$.actorRole")).isEqualTo("MAGISTRAT");
            assertThat(JsonPath.<String>read(contenu, "$.resource")).isEqualTo("/dossiers/" + id + "/examen");
            assertThat(JsonPath.<String>read(contenu, "$.sourceIp")).isEqualTo("203.0.113.7");
        });
    }

    // ---------- Jetons : seul un jeton d'accès signé par auth-service est accepté ----------

    private static String jeton(boolean intermediaireMfa) {
        SecretKeySpec cle = new SecretKeySpec(
            "test-only-secret-0123456789-abcdefghij".getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        Instant maintenant = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder().issuer("dop-auth-service").subject("juge@test.ma")
            .issuedAt(maintenant).expiresAt(maintenant.plusSeconds(300))
            .claim("role", "MAGISTRAT").claim("ressort", "CRC_RABAT");
        if (intermediaireMfa) claims.claim("purpose", "mfa");
        return new NimbusJwtEncoder(new ImmutableSecret<>(cle))
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims.build())).getTokenValue();
    }

    @Test void a_real_access_token_carries_role_and_jurisdiction_but_the_mfa_step_token_is_refused() throws Exception {
        recevoir(43, "CRC_RABAT");
        mvc.perform(get("/dossiers").header("Authorization", "Bearer " + jeton(false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/dossiers").header("Authorization", "Bearer " + jeton(true)))
            .andExpect(status().isUnauthorized());
    }
}
