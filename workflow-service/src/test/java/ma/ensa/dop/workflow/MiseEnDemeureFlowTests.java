package ma.ensa.dop.workflow;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.commons.test.HorlogeReglable;
import ma.ensa.dop.workflow.amqp.ConsommateurDepots;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.EtapeDossierRepository;
import ma.ensa.dop.workflow.repository.ObservationRepository;
import ma.ensa.dop.workflow.service.MiseEnDemeureService;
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
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S29 (mise en demeure automatique après l'échéance, notification, audit) et S72 (transmission au parquet après
 * une mise en demeure restée sans régularisation). L'horloge réglable fait passer les délais légaux.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(HorlogeReglable.Config.class)
class MiseEnDemeureFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    /** Observation émise le 10/12/2026 : réponse attendue au plus tard le 08/02/2027 (60 jours). */
    private static final LocalDate ECHEANCE = LocalDate.of(2027, 2, 8);
    /** Contrôle du 09/02/2027 : régularisation attendue au plus tard le 10/04/2027 (60 jours). */
    private static final LocalDate CONTROLE = ECHEANCE.plusDays(1);
    private static final LocalDate LIMITE_REGULARISATION = LocalDate.of(2027, 4, 10);

    @Autowired MockMvc mvc;
    @Autowired ConsommateurDepots consommateur;
    @Autowired MiseEnDemeureService controle;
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

    private long dossierEnExamen(long declarationId, String declarant, String ressort) throws Exception {
        consommateur.recevoir(MessageBuilder.withBody("""
            {"declarationId":%d,"numeroDepot":"DOP-2026-%06d","declarantEmail":"%s","type":"INITIALE",
             "anneeReference":2026,"soumiseLe":"2026-12-09T09:00:00Z","categorieAssujetti":"FONCTIONNAIRE_ETAT",
             "ressort":"%s"}""".formatted(declarationId, declarationId, declarant, ressort)
            .getBytes(StandardCharsets.UTF_8)).build());
        long id = dossiers.findByDeclarationId(declarationId).orElseThrow().getId();
        mvc.perform(post("/dossiers/" + id + "/examen").with(magistrat(ressort))).andExpect(status().isOk());
        return id;
    }

    private long dossierEnExamen(long declarationId, String declarant) throws Exception {
        return dossierEnExamen(declarationId, declarant, "CRC_RABAT");
    }

    private long observer(long dossierId) throws Exception {
        String json = mvc.perform(post("/dossiers/" + dossierId + "/observations").with(juge()).contentType(JSON)
                .content(texte("Justifier l'origine des fonds")))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(json, "$.observations[*].id");
        return ids.get(ids.size() - 1).longValue();
    }

    /** Dossier mis en demeure par le contrôle du 09/02/2027. */
    private long dossierMisEnDemeure(long declarationId, String declarant) throws Exception {
        long id = dossierEnExamen(declarationId, declarant);
        observer(id);
        le(CONTROLE, 2, 0);
        assertThat(controle.verifierDelais()).isEqualTo(1);
        return id;
    }

    private void le(LocalDate jour, int heure, int minute) {
        horloge.regler(jour.atTime(LocalTime.of(heure, minute)).atZone(HorlogeReglable.MAROC).toInstant());
    }

    private static RequestPostProcessor magistrat(String ressort) {
        return jwt().jwt(j -> j.subject("juge@test.ma").claim("ressort", ressort))
            .authorities(new SimpleGrantedAuthority("ROLE_MAGISTRAT"));
    }
    private static RequestPostProcessor juge() { return magistrat("CRC_RABAT"); }
    private static RequestPostProcessor declarant(String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_DECLARANT"));
    }
    private static RequestPostProcessor sara() { return declarant("sara@test.ma"); }
    private static String texte(String t) { return "{\"texte\":\"" + t + "\"}"; }
    private static String motif(String m) { return "{\"motif\":\"" + m + "\"}"; }
    private static String reponse(long dossierId, long observationId) {
        return "/mes-dossiers/" + dossierId + "/observations/" + observationId + "/reponse";
    }
    private static String transmission(long dossierId) { return "/dossiers/" + dossierId + "/transmission-parquet"; }

    private List<EvenementSortant> annonces(String cle) {
        return sortants.findAll().stream().filter(e -> e.getCleRoutage().equals(cle)).toList();
    }

    // ---------- S29 : mise en demeure automatique ----------

    @Test void the_deadline_day_is_left_to_the_declarant() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        observer(id);
        le(ECHEANCE, 23, 30);

        assertThat(controle.verifierDelais()).isZero();
        mvc.perform(get("/dossiers/" + id).with(juge())).andExpect(jsonPath("$.statut").value("OBSERVATION_EMISE"));
        assertThat(annonces("dossier.mise-en-demeure")).isEmpty();
    }

    @Test void the_daily_check_puts_the_declarant_on_notice_once_the_deadline_has_passed() throws Exception {
        long id = dossierEnExamen(43, "sara@test.ma");
        long obs = observer(id);
        le(CONTROLE, 2, 0);

        assertThat(controle.verifierDelais()).isEqualTo(1);

        mvc.perform(get("/dossiers/" + id).with(juge()))
            .andExpect(jsonPath("$.statut").value("MISE_EN_DEMEURE"))
            .andExpect(jsonPath("$.libelleStatut").value("Mise en demeure"))
            .andExpect(jsonPath("$.observations[0].enAttente").value(true))
            .andExpect(jsonPath("$.observations[0].miseEnDemeureLe").value(horloge.instant().toString()))
            .andExpect(jsonPath("$.observations[0].echeanceRegularisation").value(LIMITE_REGULARISATION.toString()));
        mvc.perform(get("/dossiers/" + id + "/historique").with(juge()))
            .andExpect(jsonPath("$.length()").value(4))
            .andExpect(jsonPath("$[3].ancienStatut").value("OBSERVATION_EMISE"))
            .andExpect(jsonPath("$[3].nouveauStatut").value("MISE_EN_DEMEURE"))
            .andExpect(jsonPath("$[3].acteur").value("systeme"))
            .andExpect(jsonPath("$[3].libelle").value("Mise en demeure : aucune réponse à l'échéance du 08/02/2027, "
                + "régularisation attendue au plus tard le 10/04/2027"));

        // Notification du déclarant (S71) : références et dates, aucun contenu de l'observation.
        List<EvenementSortant> notifications = annonces("dossier.mise-en-demeure");
        assertThat(notifications).hasSize(1);
        String contenu = notifications.get(0).getContenu();
        assertThat(JsonPath.<Integer>read(contenu, "$.dossierId").longValue()).isEqualTo(id);
        assertThat(JsonPath.<Integer>read(contenu, "$.observationId").longValue()).isEqualTo(obs);
        assertThat(JsonPath.<String>read(contenu, "$.declarantEmail")).isEqualTo("sara@test.ma");
        assertThat(JsonPath.<String>read(contenu, "$.numeroDepot")).isEqualTo("DOP-2026-000043");
        assertThat(JsonPath.<String>read(contenu, "$.echeanceObservation")).isEqualTo(ECHEANCE.toString());
        assertThat(JsonPath.<String>read(contenu, "$.echeanceRegularisation")).isEqualTo(LIMITE_REGULARISATION.toString());
        assertThat(contenu).doesNotContain("fonds").doesNotContain("juge@test.ma");

        // Trace d'audit de l'action système.
        List<String> audit = annonces("audit.workflow-service").stream().map(EvenementSortant::getContenu)
            .filter(c -> JsonPath.<String>read(c, "$.action").equals("MISE_EN_DEMEURE")).toList();
        assertThat(audit).hasSize(1);
        assertThat(JsonPath.<String>read(audit.get(0), "$.actor")).isEqualTo("systeme");
        assertThat(JsonPath.<String>read(audit.get(0), "$.resource")).isEqualTo("/dossiers/" + id);
        assertThat(JsonPath.<String>read(audit.get(0), "$.outcome")).isEqualTo("SUCCES");

        // Contrôle idempotent : rien de plus le lendemain.
        le(CONTROLE.plusDays(1), 2, 0);
        assertThat(controle.verifierDelais()).isZero();
        assertThat(annonces("dossier.mise-en-demeure")).hasSize(1);
    }

    @Test void only_unanswered_observations_are_put_on_notice() throws Exception {
        long repondu = dossierEnExamen(43, "sara@test.ma");
        long obs = observer(repondu);
        long enRetard = dossierEnExamen(44, "omar@test.ma");
        observer(enRetard);
        long sansObservation = dossierEnExamen(45, "nadia@test.ma");
        le(ECHEANCE, 9, 0);
        mvc.perform(post(reponse(repondu, obs)).with(sara()).contentType(JSON).content(texte("Acte de vente joint")))
            .andExpect(status().isOk());

        le(CONTROLE, 2, 0);
        assertThat(controle.verifierDelais()).isEqualTo(1);

        assertThat(dossiers.findById(repondu).orElseThrow().getStatut().name()).isEqualTo("REPONSE_RECUE");
        assertThat(dossiers.findById(enRetard).orElseThrow().getStatut().name()).isEqualTo("MISE_EN_DEMEURE");
        assertThat(dossiers.findById(sansObservation).orElseThrow().getStatut().name()).isEqualTo("EN_EXAMEN");
    }

    @Test void the_declarant_sees_the_notice_and_may_still_regularise() throws Exception {
        long id = dossierMisEnDemeure(43, "sara@test.ma");
        long obs = observations.findByDossierIdOrderByEmiseLeAscIdAsc(id).get(0).getId();

        mvc.perform(get("/mes-dossiers/" + id).with(sara()))
            .andExpect(jsonPath("$.statut").value("MISE_EN_DEMEURE"))
            .andExpect(jsonPath("$.observations[0].echeance").value(ECHEANCE.toString()))
            .andExpect(jsonPath("$.observations[0].echeanceRegularisation").value(LIMITE_REGULARISATION.toString()));

        le(LIMITE_REGULARISATION, 22, 0);
        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("Relevés bancaires joints")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("REPONSE_RECUE"))
            .andExpect(jsonPath("$.observations[0].horsDelai").value(true))
            .andExpect(jsonPath("$.observations[0].reponse").value("Relevés bancaires joints"));
        mvc.perform(get("/dossiers/" + id + "/historique").with(juge()))
            .andExpect(jsonPath("$[4].ancienStatut").value("MISE_EN_DEMEURE"))
            .andExpect(jsonPath("$[4].nouveauStatut").value("REPONSE_RECUE"))
            .andExpect(jsonPath("$[4].libelle").value("Régularisation reçue dans le délai de la mise en demeure"));

        // Régularisé : plus de transmission au parquet possible, le magistrat reprend l'examen.
        le(LIMITE_REGULARISATION.plusDays(1), 9, 0);
        mvc.perform(post(transmission(id)).with(juge()).contentType(JSON).content(motif("Défaut de régularisation")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.statut").value("REPONSE_RECUE"));
        mvc.perform(post("/dossiers/" + id + "/cloture").with(juge()).contentType(JSON).content(motif("Situation régularisée")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("CLOTURE"));
    }

    @Test void a_late_regularisation_is_still_accepted_until_the_transmission() throws Exception {
        long id = dossierMisEnDemeure(43, "sara@test.ma");
        long obs = observations.findByDossierIdOrderByEmiseLeAscIdAsc(id).get(0).getId();

        le(LIMITE_REGULARISATION.plusDays(3), 10, 0);
        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("Pièces jointes")))
            .andExpect(status().isOk());
        mvc.perform(get("/dossiers/" + id + "/historique").with(juge()))
            .andExpect(jsonPath("$[4].libelle").value("Régularisation reçue après le délai fixé par la mise en demeure"));
    }

    @Test void during_the_notice_the_magistrate_neither_observes_again_nor_closes() throws Exception {
        long id = dossierMisEnDemeure(43, "sara@test.ma");

        mvc.perform(post("/dossiers/" + id + "/observations").with(juge()).contentType(JSON).content(texte("Une autre")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Une observation attend déjà la réponse du déclarant"));
        mvc.perform(post("/dossiers/" + id + "/cloture").with(juge()).contentType(JSON).content(motif("Classement")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value(
                "Dossier en mise en demeure : attendre la régularisation du déclarant ou le transmettre au parquet"));
    }

    // ---------- S72 : transmission au parquet ----------

    @Test void the_transmission_waits_for_the_end_of_the_regularisation_period() throws Exception {
        long id = dossierMisEnDemeure(43, "sara@test.ma");

        le(LIMITE_REGULARISATION, 23, 0);
        mvc.perform(post(transmission(id)).with(juge()).contentType(JSON).content(motif("Défaut de régularisation")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.statut").value("MISE_EN_DEMEURE"))
            .andExpect(jsonPath("$.error").value("Le déclarant peut régulariser jusqu'au 10/04/2027 inclus : "
                + "transmission au parquet possible à partir du 11/04/2027"));

        le(LIMITE_REGULARISATION.plusDays(1), 9, 0);
        mvc.perform(post(transmission(id)).with(juge()).contentType(JSON).content(motif("Défaut de régularisation")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.statut").value("TRANSMIS_PARQUET"))
            .andExpect(jsonPath("$.libelleStatut").value("Transmis au parquet"))
            .andExpect(jsonPath("$.transmisPar").value("juge@test.ma"))
            .andExpect(jsonPath("$.transmisLe").value(horloge.instant().toString()))
            .andExpect(jsonPath("$.motifTransmission").value("Défaut de régularisation"));
        mvc.perform(get("/dossiers/" + id + "/historique").with(juge()))
            .andExpect(jsonPath("$[4].ancienStatut").value("MISE_EN_DEMEURE"))
            .andExpect(jsonPath("$[4].nouveauStatut").value("TRANSMIS_PARQUET"))
            .andExpect(jsonPath("$[4].acteur").value("juge@test.ma"))
            .andExpect(jsonPath("$[4].libelle").value(
                "Dossier transmis au parquet : aucune régularisation à l'issue de la mise en demeure"));

        // Motif chiffré au repos ; accès tracé dans l'audit.
        String stocke = jdbc.queryForObject("select motif_transmission from dossiers where id = ?", String.class, id);
        assertThat(stocke).startsWith("v1:").doesNotContain("régularisation");
        assertThat(annonces("audit.workflow-service")).extracting(e -> JsonPath.<String>read(e.getContenu(), "$.action"))
            .contains("TRANSMISSION_PARQUET");
    }

    @Test void a_transmitted_case_is_final() throws Exception {
        long id = dossierMisEnDemeure(43, "sara@test.ma");
        long obs = observations.findByDossierIdOrderByEmiseLeAscIdAsc(id).get(0).getId();
        le(LIMITE_REGULARISATION.plusDays(1), 9, 0);
        mvc.perform(post(transmission(id)).with(juge()).contentType(JSON).content(motif("Défaut de régularisation")))
            .andExpect(status().isOk());

        mvc.perform(post(transmission(id)).with(juge()).contentType(JSON).content(motif("Encore")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Dossier transmis au parquet : aucune modification n'est possible"));
        mvc.perform(post("/dossiers/" + id + "/cloture").with(juge()).contentType(JSON).content(motif("Classement")))
            .andExpect(status().isConflict());
        mvc.perform(post(reponse(id, obs)).with(sara()).contentType(JSON).content(texte("Trop tard")))
            .andExpect(status().isConflict());

        // Le déclarant voit le statut, jamais le motif ni le magistrat.
        String vue = mvc.perform(get("/mes-dossiers/" + id).with(sara()))
            .andExpect(jsonPath("$.statut").value("TRANSMIS_PARQUET"))
            .andExpect(jsonPath("$.libelleStatut").value("Transmis au parquet"))
            .andReturn().getResponse().getContentAsString();
        assertThat(vue).doesNotContain("Défaut de régularisation").doesNotContain("juge@test.ma");
    }

    @Test void only_a_case_on_notice_of_the_magistrates_jurisdiction_can_be_transmitted() throws Exception {
        long enExamen = dossierEnExamen(43, "sara@test.ma");
        mvc.perform(post(transmission(enExamen)).with(juge()).contentType(JSON).content(motif("Défaut de déclaration")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value(
                "Seul un dossier mis en demeure et resté sans régularisation peut être transmis au parquet"));

        long id = dossierMisEnDemeure(44, "omar@test.ma");
        le(LIMITE_REGULARISATION.plusDays(1), 9, 0);
        mvc.perform(post(transmission(id)).with(juge()).contentType(JSON).content(motif(" ")))
            .andExpect(status().isBadRequest());
        mvc.perform(post(transmission(id)).with(magistrat("CRC_FES")).contentType(JSON).content(motif("Hors ressort")))
            .andExpect(status().isNotFound());
        mvc.perform(post(transmission(id)).with(declarant("omar@test.ma")).contentType(JSON).content(motif("Moi ?")))
            .andExpect(status().isForbidden());
        mvc.perform(post(transmission(id)).contentType(JSON).content(motif("Anonyme")))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/dossiers/" + id).with(juge())).andExpect(jsonPath("$.statut").value("MISE_EN_DEMEURE"));
    }
}
