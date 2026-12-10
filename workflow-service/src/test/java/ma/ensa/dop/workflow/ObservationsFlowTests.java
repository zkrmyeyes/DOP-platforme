package ma.ensa.dop.workflow;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.commons.test.HorlogeReglable;
import ma.ensa.dop.workflow.amqp.ConsommateurDepots;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.EtapeDossierRepository;
import ma.ensa.dop.workflow.repository.ObservationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S27 (observation, délai de 60 jours déclenché) et S28 (réponse horodatée du déclarant, dans ou hors délai). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(HorlogeReglable.Config.class)
class ObservationsFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    /** 10/12/2026 à 10:00 UTC = 10:00 à Casablanca (UTC+0 en décembre) ; échéance à 60 jours : 08/02/2027. */
    private static final LocalDate ECHEANCE = LocalDate.of(2027, 2, 8);

    @Autowired MockMvc mvc;
    @Autowired ConsommateurDepots consommateur;
    @Autowired DossierRepository dossiers;
    @Autowired EtapeDossierRepository etapes;
    @Autowired ObservationRepository observations;
    @Autowired EvenementSortantRepository sortants;
    @Autowired JdbcTemplate jdbc;
    @Autowired HorlogeReglable horloge;

    @BeforeEach void preparer() {
        horloge.regler(HorlogeReglable.DEPART);
        observations.deleteAll();
        etapes.deleteAll();
        dossiers.deleteAll();
        sortants.deleteAll();
    }

    // ---------- outils ----------

    private long dossierEnExamen(long declarationId, String declarant) throws Exception {
        consommateur.recevoir(MessageBuilder.withBody("""
            {"declarationId":%d,"numeroDepot":"DOP-2026-%06d","declarantEmail":"%s","type":"INITIALE",
             "anneeReference":2026,"soumiseLe":"2026-12-09T09:00:00Z","categorieAssujetti":"FONCTIONNAIRE_ETAT",
             "ressort":"CRC_RABAT"}""".formatted(declarationId, declarationId, declarant)
            .getBytes(StandardCharsets.UTF_8)).build());
        long id = dossiers.findByDeclarationId(declarationId).orElseThrow().getId();
        mvc.perform(post("/dossiers/" + id + "/examen").with(juge())).andExpect(status().isOk());
        return id;
    }

    private static RequestPostProcessor juge() {
        return jwt().jwt(j -> j.subject("juge@test.ma").claim("ressort", "CRC_RABAT"))
            .authorities(new SimpleGrantedAuthority("ROLE_MAGISTRAT"));
    }
    private static RequestPostProcessor declarant(String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_DECLARANT"));
    }
    private static RequestPostProcessor sara() { return declarant("sara@test.ma"); }
    private static RequestPostProcessor as(String role) {
        return jwt().jwt(j -> j.subject("x@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static String texte(String t) { return "{\"texte\":\"" + t + "\"}"; }

    private long observer(long dossierId, String texte) throws Exception {
        String json = mvc.perform(post("/dossiers/" + dossierId + "/observations").with(juge()).contentType(JSON)
                .content(texte(texte)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(json, "$.observations[*].id");
        return ids.get(ids.size() - 1).longValue();
    }

    private String reponse(long dossierId, long observationId) {
        return "/mes-dossiers/" + dossierId + "/observations/" + observationId + "/reponse";
    }

    // ---------- S27 : observation ----------

    @Test void an_observation_is_recorded_and_starts_the_60_day_response_period() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        mvc.perform(post("/dossiers/" + id + "/observations").with(juge()).contentType(JSON)
                .content(texte("Justifier l'origine des fonds du bien n°1")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("OBSERVATION_EMISE"))
            .andExpect(jsonPath("$.observations.length()").value(1))
            .andExpect(jsonPath("$.observations[0].texte").value("Justifier l'origine des fonds du bien n°1"))
            .andExpect(jsonPath("$.observations[0].auteur").value("juge@test.ma"))
            .andExpect(jsonPath("$.observations[0].emiseLe").value("2026-12-10T10:00:00Z"))
            .andExpect(jsonPath("$.observations[0].delaiJours").value(60))
            .andExpect(jsonPath("$.observations[0].echeance").value(ECHEANCE.toString()))
            .andExpect(jsonPath("$.observations[0].enAttente").value(true));

        mvc.perform(get("/dossiers/" + id + "/historique").with(juge()))
            .andExpect(jsonPath("$[2].nouveauStatut").value("OBSERVATION_EMISE"))
            .andExpect(jsonPath("$[2].libelle").value("Observation émise, réponse attendue au plus tard le 08/02/2027"));
    }

    @Test void the_declarant_is_announced_the_deadline_without_the_observation_text() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        long obs = observer(id, "Texte confidentiel de l'observation");

        List<EvenementSortant> annonces = sortants.findAll().stream()
            .filter(e -> e.getCleRoutage().equals("dossier.observation.emise")).toList();
        assertThat(annonces).hasSize(1);
        String contenu = annonces.get(0).getContenu();
        assertThat(JsonPath.<Integer>read(contenu, "$.dossierId").longValue()).isEqualTo(id);
        assertThat(JsonPath.<Integer>read(contenu, "$.observationId").longValue()).isEqualTo(obs);
        assertThat(JsonPath.<String>read(contenu, "$.declarantEmail")).isEqualTo("sara@test.ma");
        assertThat(JsonPath.<String>read(contenu, "$.numeroDepot")).isEqualTo("DOP-2026-000043");
        assertThat(JsonPath.<Integer>read(contenu, "$.delaiJours")).isEqualTo(60);
        assertThat(JsonPath.<String>read(contenu, "$.echeance")).isEqualTo(ECHEANCE.toString());
        assertThat(contenu).doesNotContain("confidentiel").doesNotContain("juge@test.ma");
    }

    @Test void observation_transitions_are_controlled() throws Exception {
        consommateur.recevoir(MessageBuilder.withBody("""
            {"declarationId":50,"numeroDepot":"DOP-2026-000050","declarantEmail":"sara@test.ma","type":"INITIALE",
             "anneeReference":2026,"soumiseLe":"2026-12-09T09:00:00Z","ressort":"CRC_RABAT"}"""
            .getBytes(StandardCharsets.UTF_8)).build());
        long ouvert = dossiers.findByDeclarationId(50L).orElseThrow().getId();
        mvc.perform(post("/dossiers/" + ouvert + "/observations").with(juge()).contentType(JSON).content(texte("Trop tôt")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Ouvrir l'examen du dossier avant d'émettre une observation"));

        long id = dossierEnExamen(43, "sara@test.ma");
        observer(id, "Première observation");
        mvc.perform(post("/dossiers/" + id + "/observations").with(juge()).contentType(JSON).content(texte("Seconde")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Une observation attend déjà la réponse du déclarant"));
        mvc.perform(post("/dossiers/" + id + "/cloture").with(juge()).contentType(JSON).content("{\"motif\":\"Conforme\"}"))
            .andExpect(status().isConflict());
    }

    @Test void observation_and_answer_texts_are_validated_and_encrypted_at_rest() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        mvc.perform(post("/dossiers/" + id + "/observations").with(juge()).contentType(JSON).content(texte(" ")))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/dossiers/" + id + "/observations").with(juge()).contentType(JSON).content(texte("x".repeat(4001))))
            .andExpect(status().isBadRequest());
        long obs = observer(id, "Préciser la valeur du véhicule");
        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("")))
            .andExpect(status().isBadRequest());
        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("Valeur : 85 000 MAD")))
            .andExpect(status().isOk());

        String observation = jdbc.queryForObject("select texte from observations where id = ?", String.class, obs);
        String reponse = jdbc.queryForObject("select reponse from observations where id = ?", String.class, obs);
        assertThat(observation).startsWith("v1:").doesNotContain("véhicule");
        assertThat(reponse).startsWith("v1:").doesNotContain("85 000");
    }

    // ---------- S28 : réponse du déclarant ----------

    @Test void the_declarant_sees_only_his_cases_and_never_the_magistrate() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        dossierEnExamen(44, "omar@test.ma");
        observer(id, "Justifier le revenu locatif");

        String json = mvc.perform(get("/mes-dossiers").with(sara()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(id))
            .andExpect(jsonPath("$[0].numeroDepot").value("DOP-2026-000043"))
            .andExpect(jsonPath("$[0].juridiction").value("Cour régionale des comptes de Rabat"))
            .andExpect(jsonPath("$[0].statut").value("OBSERVATION_EMISE"))
            .andExpect(jsonPath("$[0].observations[0].texte").value("Justifier le revenu locatif"))
            .andExpect(jsonPath("$[0].observations[0].echeance").value(ECHEANCE.toString()))
            .andExpect(jsonPath("$[0].observations[0].enAttente").value(true))
            .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain("juge@test.ma").doesNotContain("auteur");

        mvc.perform(get("/mes-dossiers/" + id).with(declarant("omar@test.ma"))).andExpect(status().isNotFound());
        mvc.perform(get("/mes-dossiers").with(declarant("nadia@test.ma")))
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test void an_answer_within_60_days_is_timestamped_and_updates_the_status() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        long obs = observer(id, "Justifier le revenu locatif");
        horloge.avancer(Duration.ofDays(59));

        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("Bail joint, 4 000 MAD par mois")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("REPONSE_RECUE"))
            .andExpect(jsonPath("$.observations[0].reponse").value("Bail joint, 4 000 MAD par mois"))
            .andExpect(jsonPath("$.observations[0].repondueLe").value("2027-02-07T10:00:00Z"))
            .andExpect(jsonPath("$.observations[0].horsDelai").value(false))
            .andExpect(jsonPath("$.observations[0].enAttente").value(false));

        mvc.perform(get("/dossiers/" + id).with(juge()))
            .andExpect(jsonPath("$.statut").value("REPONSE_RECUE"))
            .andExpect(jsonPath("$.observations[0].reponse").value("Bail joint, 4 000 MAD par mois"));
        mvc.perform(get("/dossiers/" + id + "/historique").with(juge()))
            .andExpect(jsonPath("$[3].nouveauStatut").value("REPONSE_RECUE"))
            .andExpect(jsonPath("$[3].acteur").value("sara@test.ma"))
            .andExpect(jsonPath("$[3].libelle").value("Réponse reçue dans le délai"));
    }

    @Test void the_deadline_day_is_still_on_time_and_the_day_after_is_late() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        long obs = observer(id, "Première observation");
        horloge.regler(ECHEANCE.atTime(23, 30).atZone(HorlogeReglable.MAROC).toInstant());
        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("Le dernier jour")))
            .andExpect(jsonPath("$.observations[0].horsDelai").value(false));

        mvc.perform(post("/dossiers/" + id + "/observations").with(juge()).contentType(JSON).content(texte("Seconde")))
            .andExpect(status().isOk());
        long seconde = observations.findByDossierIdOrderByEmiseLeAscIdAsc(id).get(1).getId();
        horloge.avancer(Duration.ofDays(61));
        mvc.perform(post(reponse(id, seconde)).with(sara()).contentType(JSON).content(texte("En retard")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.observations[1].horsDelai").value(true));
        mvc.perform(get("/dossiers/" + id + "/historique").with(juge()))
            .andExpect(jsonPath("$[5].libelle").value("Réponse reçue hors délai"));
    }

    @Test void an_answer_is_given_once_by_the_declarant_only() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        long autre = dossierEnExamen(44, "omar@test.ma");
        long obs = observer(id, "Justifier le revenu locatif");
        long obsAutre = observer(autre, "Observation pour Omar");

        mvc.perform(post(reponse(id, obs)).with(declarant("omar@test.ma")).contentType(JSON).content(texte("Pas moi")))
            .andExpect(status().isNotFound());
        mvc.perform(post(reponse(id, obsAutre)).with(sara()).contentType(JSON).content(texte("Mauvais dossier")))
            .andExpect(status().isNotFound());
        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("Réponse")))
            .andExpect(status().isOk());
        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("Encore")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Cette observation a déjà reçu une réponse"));
    }

    @Test void after_an_answer_the_magistrate_may_observe_again_or_close() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        long obs = observer(id, "Première");
        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("Réponse"))).andExpect(status().isOk());
        mvc.perform(post("/dossiers/" + id + "/cloture").with(juge()).contentType(JSON).content("{\"motif\":\"Réponse satisfaisante\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("CLOTURE"));
        mvc.perform(get("/mes-dossiers/" + id).with(sara()))
            .andExpect(jsonPath("$.statut").value("CLOTURE"))
            .andExpect(jsonPath("$.motifCloture").doesNotExist());
        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("Trop tard")))
            .andExpect(status().isConflict());
    }

    @Test void only_declarants_use_their_space() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        long obs = observer(id, "Observation");
        for (String role : List.of("MAGISTRAT", "ADMIN", "AUTORITE_TUTELLE")) {
            mvc.perform(get("/mes-dossiers").with(as(role))).andExpect(status().isForbidden());
            mvc.perform(post(reponse(id, obs)).with(as(role)).contentType(JSON).content(texte("Réponse")))
                .andExpect(status().isForbidden());
        }
        mvc.perform(get("/mes-dossiers")).andExpect(status().isUnauthorized());
        mvc.perform(post("/dossiers/" + id + "/observations").with(sara()).contentType(JSON).content(texte("Moi ?")))
            .andExpect(status().isForbidden());
        mvc.perform(get("/mes-dossiers/" + id).with(sara()))
            .andExpect(jsonPath("$.observations[0].reponse").value(nullValue()))
            .andExpect(jsonPath("$.observations[0].emiseLe").value(notNullValue()));
    }

    @Test void observations_and_answers_are_logged() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        long obs = observer(id, "Observation");
        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("Réponse"))).andExpect(status().isOk());
        List<String> actions = sortants.findAll().stream()
            .filter(e -> e.getCleRoutage().equals("audit.workflow-service"))
            .map(e -> JsonPath.<String>read(e.getContenu(), "$.action")).toList();
        assertThat(actions).contains("EXAMEN", "OBSERVATION", "REPONSE");
    }
}
