package ma.ensa.dop.workflow;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.commons.parametres.ParametreLegalRepository;
import ma.ensa.dop.commons.test.HorlogeReglable;
import ma.ensa.dop.workflow.amqp.ConsommateurDepots;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.EtapeDossierRepository;
import ma.ensa.dop.workflow.repository.ObservationRepository;
import ma.ensa.dop.workflow.service.MiseEnDemeureService;
import ma.ensa.dop.workflow.service.RappelEcheanceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S37 - Rappels au déclarant avant l'échéance de sa réponse à une observation (S27/S28) et avant la fin du délai de
 * régularisation d'une mise en demeure (S29), 15 jours avant par défaut (modifiable par l'administrateur).
 * L'horloge réglable fait passer les délais : observation émise le 10/12/2026, réponse attendue au plus tard le
 * 08/02/2027 ; sans réponse, mise en demeure le 09/02/2027 et régularisation attendue au plus tard le 10/04/2027.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(HorlogeReglable.Config.class)
class RappelsEcheanceFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final String RAPPEL = "echeance.rappel";
    private static final LocalDate ECHEANCE = LocalDate.of(2027, 2, 8);
    private static final LocalDate LIMITE_REGULARISATION = LocalDate.of(2027, 4, 10);

    @Autowired MockMvc mvc;
    @Autowired ConsommateurDepots consommateur;
    @Autowired RappelEcheanceService rappels;
    @Autowired MiseEnDemeureService controle;
    @Autowired DossierRepository dossiers;
    @Autowired EtapeDossierRepository etapes;
    @Autowired ObservationRepository observations;
    @Autowired ParametreLegalRepository parametres;
    @Autowired EvenementSortantRepository sortants;
    @Autowired HorlogeReglable horloge;

    @BeforeEach void preparer() {
        horloge.regler(HorlogeReglable.DEPART);
        observations.deleteAll();
        etapes.deleteAll();
        dossiers.deleteAll();
        parametres.deleteAll();
        sortants.deleteAll();
    }

    @AfterEach void retablirLesParametres() { parametres.deleteAll(); }

    // ---------- outils ----------

    private static RequestPostProcessor juge() {
        return jwt().jwt(j -> j.subject("juge@test.ma").claim("ressort", "CRC_RABAT"))
            .authorities(new SimpleGrantedAuthority("ROLE_MAGISTRAT"));
    }
    private static RequestPostProcessor declarant(String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_DECLARANT"));
    }
    private static RequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("admin@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    /** Dossier de la déclaration déposée, en examen, avec une observation émise aujourd'hui ; renvoie [dossier, observation]. */
    private long[] observationEmise(long declarationId, String declarant) throws Exception {
        consommateur.recevoir(MessageBuilder.withBody("""
            {"declarationId":%d,"numeroDepot":"DOP-2026-%06d","declarantEmail":"%s","type":"INITIALE",
             "anneeReference":2026,"soumiseLe":"2026-12-09T09:00:00Z","categorieAssujetti":"FONCTIONNAIRE_ETAT",
             "ressort":"CRC_RABAT"}""".formatted(declarationId, declarationId, declarant)
            .getBytes(StandardCharsets.UTF_8)).build());
        long id = dossiers.findByDeclarationId(declarationId).orElseThrow().getId();
        mvc.perform(post("/dossiers/" + id + "/examen").with(juge())).andExpect(status().isOk());
        String json = mvc.perform(post("/dossiers/" + id + "/observations").with(juge()).contentType(JSON)
                .content("{\"texte\":\"Justifier l'origine des fonds\"}"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(json, "$.observations[*].id");
        return new long[] {id, ids.get(ids.size() - 1).longValue()};
    }

    private void repondre(String declarant, long[] dossierObservation) throws Exception {
        mvc.perform(post("/mes-dossiers/" + dossierObservation[0] + "/observations/" + dossierObservation[1] + "/reponse")
                .with(declarant(declarant)).contentType(JSON).content("{\"texte\":\"Héritage, acte notarié joint\"}"))
            .andExpect(status().isOk());
    }

    private void le(LocalDate jour, int heure) {
        horloge.regler(jour.atTime(heure, 0).atZone(HorlogeReglable.MAROC).toInstant());
    }

    private List<String> annonces(String cle) {
        return sortants.findAll().stream().filter(e -> e.getCleRoutage().equals(cle))
            .sorted(Comparator.comparing(EvenementSortant::getId)).map(EvenementSortant::getContenu).toList();
    }

    private List<String> rappelsEnvoyes(String champ) {
        return annonces(RAPPEL).stream().map(c -> JsonPath.read(c, "$." + champ).toString()).toList();
    }

    // ---------- tests ----------

    @Test void the_declarant_is_reminded_once_before_the_response_deadline_unless_already_answered() throws Exception {
        long[] sara = observationEmise(41, "sara@test.ma");
        long[] omar = observationEmise(42, "omar@test.ma");
        le(LocalDate.of(2026, 12, 15), 10);
        repondre("omar@test.ma", omar);                       // Omar a répondu : jamais de rappel

        le(LocalDate.of(2027, 1, 23), 8);                     // 16 jours avant l'échéance
        assertThat(rappels.envoyerRappels()).isZero();
        le(LocalDate.of(2027, 1, 24), 8);                     // 15 jours avant
        assertThat(rappels.envoyerRappels()).isEqualTo(1);

        String rappel = annonces(RAPPEL).get(0);
        assertThat(JsonPath.<String>read(rappel, "$.reference")).isEqualTo("observation:" + sara[1]);
        assertThat(JsonPath.<String>read(rappel, "$.nature")).isEqualTo("REPONSE_OBSERVATION");
        assertThat(JsonPath.<String>read(rappel, "$.destinataire")).isEqualTo("sara@test.ma");
        assertThat(JsonPath.<String>read(rappel, "$.echeance")).isEqualTo(ECHEANCE.toString());
        assertThat(JsonPath.<Number>read(rappel, "$.declarationId").longValue()).isEqualTo(41);
        assertThat(JsonPath.<String>read(rappel, "$.numeroDepot")).isEqualTo("DOP-2026-000041");
        assertThat(rappel).doesNotContain("origine des fonds");                       // aucun contenu métier

        // Trace d'audit ; le dossier ne change pas de statut.
        List<String> audit = annonces("audit.workflow-service").stream()
            .filter(c -> JsonPath.<String>read(c, "$.action").equals("RAPPEL_ECHEANCE")).toList();
        assertThat(audit).singleElement().satisfies(c -> {
            assertThat(JsonPath.<String>read(c, "$.actor")).isEqualTo("systeme");
            assertThat(JsonPath.<String>read(c, "$.resource")).isEqualTo("/dossiers/" + sara[0]);
            assertThat(JsonPath.<String>read(c, "$.details")).isEqualTo(
                "reponse, observation=" + sara[1] + ", echeance=" + ECHEANCE);
        });
        mvc.perform(get("/dossiers/" + sara[0]).with(juge())).andExpect(jsonPath("$.statut").value("OBSERVATION_EMISE"));

        // Une seule fois, jusqu'au dernier jour du délai (tâche planifiée du lendemain comprise).
        assertThat(rappels.envoyerRappels()).isZero();
        le(LocalDate.of(2027, 1, 25), 8);
        rappels.rappelsPlanifies();
        assertThat(rappelsEnvoyes("destinataire")).containsExactly("sara@test.ma");
        le(ECHEANCE, 8);
        assertThat(rappels.envoyerRappels()).isZero();

        // La réponse reste possible après le rappel et ne l'efface pas.
        repondre("sara@test.ma", sara);
        assertThat(observations.findById(sara[1]).orElseThrow().getRappelReponseLe()).isNotNull();
        assertThat(rappelsEnvoyes("destinataire")).containsExactly("sara@test.ma");
    }

    @Test void after_a_formal_notice_the_declarant_is_reminded_before_the_end_of_the_regularisation_period() throws Exception {
        long[] sara = observationEmise(43, "sara@test.ma");
        long[] omar = observationEmise(44, "omar@test.ma");
        le(ECHEANCE.plusDays(1), 2);
        assertThat(controle.verifierDelais()).isEqualTo(2);  // mises en demeure du 09/02/2027
        le(LocalDate.of(2027, 2, 20), 10);
        repondre("omar@test.ma", omar);                       // Omar régularise : plus de rappel

        le(LocalDate.of(2027, 3, 25), 8);                     // 16 jours avant la fin de la régularisation
        assertThat(rappels.envoyerRappels()).isZero();
        le(LocalDate.of(2027, 3, 26), 8);
        assertThat(rappels.envoyerRappels()).isEqualTo(1);

        String rappel = annonces(RAPPEL).get(0);
        assertThat(JsonPath.<String>read(rappel, "$.reference")).isEqualTo("regularisation:" + sara[1]);
        assertThat(JsonPath.<String>read(rappel, "$.nature")).isEqualTo("REGULARISATION");
        assertThat(JsonPath.<String>read(rappel, "$.destinataire")).isEqualTo("sara@test.ma");
        assertThat(JsonPath.<String>read(rappel, "$.echeance")).isEqualTo(LIMITE_REGULARISATION.toString());
        assertThat(JsonPath.<String>read(rappel, "$.numeroDepot")).isEqualTo("DOP-2026-000043");
        assertThat(observations.findById(sara[1]).orElseThrow().getRappelRegularisationLe())
            .isEqualTo(LocalDate.of(2027, 3, 26).atTime(8, 0).atZone(HorlogeReglable.MAROC).toInstant());
        assertThat(annonces("audit.workflow-service").stream()
            .filter(c -> JsonPath.<String>read(c, "$.action").equals("RAPPEL_ECHEANCE")).toList())
            .singleElement().satisfies(c -> {
                assertThat(JsonPath.<String>read(c, "$.resource")).isEqualTo("/dossiers/" + sara[0]);
                assertThat(JsonPath.<String>read(c, "$.details")).isEqualTo(
                    "regularisation, observation=" + sara[1] + ", echeance=" + LIMITE_REGULARISATION);
            });
        mvc.perform(get("/dossiers/" + sara[0]).with(juge())).andExpect(jsonPath("$.statut").value("MISE_EN_DEMEURE"));

        assertThat(rappels.envoyerRappels()).isZero();
        le(LIMITE_REGULARISATION, 8);
        assertThat(rappels.envoyerRappels()).isZero();
        assertThat(rappelsEnvoyes("reference")).containsExactly("regularisation:" + sara[1]);
    }

    @Test void a_reminder_missed_by_the_scheduler_is_caught_up_but_never_after_the_deadline() throws Exception {
        long[] sara = observationEmise(45, "sara@test.ma");
        long[] omar = observationEmise(46, "omar@test.ma");
        // Service arrêté du 24/01 au 08/02 au matin : le passage du 08/02 rattrape le rappel (dernier jour du délai).
        le(ECHEANCE, 8);
        assertThat(rappels.envoyerRappels()).isEqualTo(2);
        // Échéance passée : plus de rappel de réponse, la mise en demeure prend le relais (S29).
        horloge.regler(HorlogeReglable.DEPART);
        long[] nadia = observationEmise(47, "nadia@test.ma");
        le(ECHEANCE.plusDays(1), 8);
        assertThat(rappels.envoyerRappels()).isZero();
        assertThat(rappelsEnvoyes("reference")).containsExactly("observation:" + sara[1], "observation:" + omar[1]);
        assertThat(observations.findById(nadia[1]).orElseThrow().getRappelReponseLe()).isNull();
    }

    @Test void the_administrator_sets_how_many_days_before_the_deadline_the_reminder_leaves() throws Exception {
        observationEmise(48, "sara@test.ma");
        le(LocalDate.of(2026, 12, 11), 8);                    // échéance dans 59 jours
        assertThat(rappels.envoyerRappels()).isZero();

        String delai = "/parametres-legaux/DELAI_RAPPEL_ECHEANCE";
        mvc.perform(put(delai).with(admin()).contentType(JSON).content("{\"valeur\":61}"))
            .andExpect(status().isBadRequest());                                        // 60 jours au plus
        mvc.perform(put(delai).with(juge()).contentType(JSON).content("{\"valeur\":60}"))
            .andExpect(status().isForbidden());
        mvc.perform(put(delai).with(admin()).contentType(JSON).content("{\"valeur\":60}"))
            .andExpect(status().isOk());

        assertThat(rappels.envoyerRappels()).isEqualTo(1);
        assertThat(rappelsEnvoyes("destinataire")).containsExactly("sara@test.ma");
    }
}
