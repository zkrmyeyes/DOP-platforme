package ma.ensa.dop.notification;

import ma.ensa.dop.notification.amqp.ConsommateurAnnonces;
import ma.ensa.dop.notification.courriel.EnvoiCourriel;
import ma.ensa.dop.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S38 (confirmation de dépôt), S71 (observation, mise en demeure avec délai) et S49 (centre de notifications). */
@SpringBootTest
@AutoConfigureMockMvc
class NotificationsFlowTests {

    /** Courriels capturés au lieu d'être journalisés. */
    static final List<String> COURRIELS = new ArrayList<>();

    @TestConfiguration
    static class Courriels {
        @Bean @Primary
        EnvoiCourriel capture() { return (dest, sujet, texte) -> COURRIELS.add(dest + "|" + sujet + "|" + texte); }
    }

    @Autowired MockMvc mvc;
    @Autowired ConsommateurAnnonces consommateur;
    @Autowired NotificationRepository notifications;

    @BeforeEach void vider() {
        notifications.deleteAll();
        COURRIELS.clear();
    }

    private static Message message(String json) {
        return MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8)).build();
    }

    private static RequestPostProcessor qui(String email) {
        return jwt().jwt(j -> j.subject(email).claim("role", "DECLARANT"));
    }

    private static final String DEPOT = """
        {"declarationId":43,"numeroDepot":"DOP-2026-000043","declarantEmail":"Sara@Test.ma","type":"INITIALE",
         "anneeReference":2026,"soumiseLe":"2026-12-10T09:59:58Z","categorieAssujetti":"FONCTIONNAIRE_ETAT",
         "ressort":"CRC_RABAT"}""";

    private static final String OBSERVATION = """
        {"dossierId":7,"declarationId":43,"numeroDepot":"DOP-2026-000043","declarantEmail":"sara@test.ma",
         "observationId":12,"emiseLe":"2026-12-10T10:00:00Z","delaiJours":60,"echeance":"2027-02-08"}""";

    private static final String MISE_EN_DEMEURE = """
        {"dossierId":7,"declarationId":43,"numeroDepot":"DOP-2026-000043","declarantEmail":"sara@test.ma",
         "observationId":12,"echeanceObservation":"2027-02-08","miseEnDemeureLe":"2027-02-09T01:00:00Z",
         "echeanceRegularisation":"2027-04-10"}""";

    @Test void deposit_is_confirmed_immediately_in_app_and_by_email() throws Exception {
        consommateur.depot(message(DEPOT));

        mvc.perform(get("/mes-notifications").with(qui("sara@test.ma")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].type").value("DEPOT_CONFIRME"))
            // heure du Maroc (Africa/Casablanca), selon les règles de fuseau du JDK
            .andExpect(jsonPath("$[0].message").value(org.hamcrest.Matchers.matchesPattern(
                "Votre déclaration n° DOP-2026-000043 a bien été déposée le 10/12/2026 à \\d{2}:59\\. "
                    + "Le récépissé est disponible dans votre espace\\.")))
            .andExpect(jsonPath("$[0].lien").value("/declarations/43"))
            .andExpect(jsonPath("$[0].lue").value(false));
        assertThat(COURRIELS).singleElement().asString().startsWith("sara@test.ma|Déclaration déposée|");
    }

    @Test void observation_and_formal_notice_state_the_deadlines() throws Exception {
        consommateur.observation(message(OBSERVATION));
        consommateur.miseEnDemeure(message(MISE_EN_DEMEURE));

        mvc.perform(get("/mes-notifications").with(qui("sara@test.ma")))
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[0].type").value("MISE_EN_DEMEURE"))
            .andExpect(jsonPath("$[0].message").value(org.hamcrest.Matchers.containsString(
                "dans un délai de 60 jours, jusqu'au 10/04/2027")))
            .andExpect(jsonPath("$[1].type").value("OBSERVATION"))
            .andExpect(jsonPath("$[1].message").value(org.hamcrest.Matchers.containsString(
                "Vous disposez de 60 jours pour y répondre, jusqu'au 08/02/2027")));
        assertThat(COURRIELS).hasSize(2);
    }

    @Test void the_same_announcement_received_twice_notifies_once() {
        consommateur.observation(message(OBSERVATION));
        consommateur.observation(message(OBSERVATION));
        assertThat(notifications.count()).isEqualTo(1);
        assertThat(COURRIELS).hasSize(1);
    }

    @Test void invalid_or_unreadable_announcements_go_to_the_dead_letter_queue() {
        assertThatThrownBy(() -> consommateur.depot(message("pas du json")))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consommateur.observation(message(OBSERVATION.replace("sara@test.ma", "pas-un-email"))))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consommateur.miseEnDemeure(message("{\"dossierId\":7}")))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(notifications.count()).isZero();
    }

    @Test void each_user_reads_and_marks_only_their_own_notifications() throws Exception {
        consommateur.depot(message(DEPOT));
        consommateur.observation(message(OBSERVATION));
        long id = notifications.findAll().get(0).getId();

        mvc.perform(get("/mes-notifications").with(qui("omar@test.ma"))).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(post("/mes-notifications/" + id + "/lue").with(qui("omar@test.ma"))).andExpect(status().isNotFound());
        mvc.perform(get("/mes-notifications/non-lues").with(qui("SARA@test.ma"))).andExpect(jsonPath("$.nombre").value(2));

        mvc.perform(post("/mes-notifications/" + id + "/lue").with(qui("sara@test.ma"))).andExpect(status().isNoContent());
        mvc.perform(get("/mes-notifications/non-lues").with(qui("sara@test.ma"))).andExpect(jsonPath("$.nombre").value(1));

        mvc.perform(post("/mes-notifications/lues").with(qui("sara@test.ma"))).andExpect(status().isNoContent());
        mvc.perform(get("/mes-notifications/non-lues").with(qui("sara@test.ma"))).andExpect(jsonPath("$.nombre").value(0));
        mvc.perform(get("/mes-notifications?limite=1").with(qui("sara@test.ma"))).andExpect(jsonPath("$", hasSize(1)));
    }

    @Test void a_password_reset_link_is_emailed_but_never_stored_as_a_notification() {
        String jeton = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789_-abcde";
        consommateur.reinitialisation(message("""
            {"email":"Sara@Test.ma","jeton":"%s","expireLe":"2026-12-10T08:30:00Z"}""".formatted(jeton)));
        assertThat(notifications.count()).isZero();
        assertThat(COURRIELS).singleElement().asString()
            .startsWith("sara@test.ma|Réinitialisation de votre mot de passe|")
            .contains("http://localhost:3000/#/reinitialisation?jeton=" + jeton);

        assertThatThrownBy(() -> consommateur.reinitialisation(message("""
            {"email":"sara@test.ma","jeton":"court","expireLe":"2026-12-10T08:30:00Z"}""")))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }

    @Test void anonymous_requests_are_refused() throws Exception {
        mvc.perform(get("/mes-notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
