package ma.ensa.dop.notification;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.notification.amqp.ConsommateurAnnonces;
import ma.ensa.dop.notification.courriel.EnvoiCourriel;
import ma.ensa.dop.notification.repository.NotificationRepository;
import ma.ensa.dop.notification.repository.NotificationRessortRepository;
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
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S32 - Écarts détectés : chaque magistrat du ressort du dossier est notifié, et lit sa notification pour lui seul. */
@SpringBootTest
@AutoConfigureMockMvc
class NotificationsRessortFlowTests {
    static final List<String> COURRIELS = new ArrayList<>();

    @TestConfiguration
    static class Courriels {
        @Bean @Primary
        EnvoiCourriel capture() { return (dest, sujet, texte) -> COURRIELS.add(dest + "|" + sujet); }
    }

    @Autowired MockMvc mvc;
    @Autowired ConsommateurAnnonces consommateur;
    @Autowired NotificationRepository notifications;
    @Autowired NotificationRessortRepository ressorts;

    @BeforeEach void vider() {
        notifications.deleteAll();
        ressorts.deleteAll();
        COURRIELS.clear();
    }

    private static Message message(String json) {
        return MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8)).build();
    }

    private static String ecarts(long dossierId, String ressort, int nombre) {
        return """
            {"dossierId":%d,"declarationId":%d,"numeroDepot":"DOP-2026-%06d","ressort":"%s","nombreEcarts":%d,
             "detectesLe":"2026-12-10T10:00:00Z"}""".formatted(dossierId, dossierId + 36, dossierId + 36, ressort, nombre);
    }

    private static RequestPostProcessor magistrat(String email, String ressort) {
        return jwt().jwt(j -> j.subject(email).claim("role", "MAGISTRAT").claim("ressort", ressort))
            .authorities(new SimpleGrantedAuthority("ROLE_MAGISTRAT"), new SimpleGrantedAuthority("RESSORT_" + ressort));
    }

    private static RequestPostProcessor declarant() {
        return jwt().jwt(j -> j.subject("agent@test.ma").claim("role", "DECLARANT"))
            .authorities(new SimpleGrantedAuthority("ROLE_DECLARANT"));
    }

    private long nonLues(RequestPostProcessor qui) throws Exception {
        String json = mvc.perform(get("/mes-notifications/non-lues").with(qui)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.<Number>read(json, "$.nombre").longValue();
    }

    @Test void every_magistrate_of_the_jurisdiction_is_notified_and_reads_it_for_themselves() throws Exception {
        consommateur.ecarts(message(ecarts(7, "CRC_RABAT", 2)));
        consommateur.ecarts(message(ecarts(7, "CRC_RABAT", 2)));       // annonce reçue deux fois
        assertThat(ressorts.count()).isEqualTo(1);
        assertThat(COURRIELS).isEmpty();                               // dans l'application seulement

        RequestPostProcessor juge1 = magistrat("Juge1@Test.ma", "CRC_RABAT");
        RequestPostProcessor juge2 = magistrat("juge2@test.ma", "CRC_RABAT");
        assertThat(nonLues(juge1)).isEqualTo(1);
        String liste = mvc.perform(get("/mes-notifications").with(juge1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(1)))
            .andExpect(jsonPath("$[0].type").value("ECARTS_DETECTES"))
            .andExpect(jsonPath("$[0].titre").value("Écarts détectés sur un dossier"))
            .andExpect(jsonPath("$[0].message").value(containsString("déclaration n° DOP-2026-000043")))
            .andExpect(jsonPath("$[0].message").value(containsString("2 écarts")))
            .andExpect(jsonPath("$[0].lien").value("/dossiers/7"))
            .andExpect(jsonPath("$[0].lue").value(false))
            .andReturn().getResponse().getContentAsString();
        long id = JsonPath.<Number>read(liste, "$[0].id").longValue();

        // lue par le premier magistrat seulement
        mvc.perform(post("/mes-notifications/" + id + "/lue").with(juge1)).andExpect(status().isNoContent());
        assertThat(nonLues(juge1)).isZero();
        assertThat(nonLues(juge2)).isEqualTo(1);
        mvc.perform(post("/mes-notifications/" + id + "/lue").with(juge2)).andExpect(status().isNotFound());
        mvc.perform(post("/mes-notifications/lues").with(juge2)).andExpect(status().isNoContent());
        assertThat(nonLues(juge2)).isZero();

        // relectures : pas de nouvelle copie
        mvc.perform(get("/mes-notifications").with(juge1)).andExpect(jsonPath("$", hasSize(1)));
        assertThat(notifications.count()).isEqualTo(2);
        // les copies ne montrent pas l'adresse du magistrat dans leur clé
        assertThat(notifications.findAll()).allSatisfy(n -> assertThat(n.getCle()).doesNotContain("juge"));

        // ni les magistrats d'un autre ressort, ni les déclarants
        assertThat(nonLues(magistrat("juge@fes.ma", "CRC_FES"))).isZero();
        mvc.perform(get("/mes-notifications").with(declarant())).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test void a_later_discrepancy_reaches_the_magistrate_who_already_read_the_previous_ones() throws Exception {
        RequestPostProcessor juge = magistrat("juge@test.ma", "CRC_RABAT");
        consommateur.ecarts(message(ecarts(7, "CRC_RABAT", 1)));
        mvc.perform(get("/mes-notifications").with(juge))
            .andExpect(jsonPath("$[0].message").value(containsString("1 écart le")));
        mvc.perform(post("/mes-notifications/lues").with(juge)).andExpect(status().isNoContent());

        consommateur.ecarts(message(ecarts(8, "CRC_RABAT", 3)));
        assertThat(nonLues(juge)).isEqualTo(1);
        mvc.perform(get("/mes-notifications").with(juge))
            .andExpect(jsonPath("$", hasSize(2)))
            .andExpect(jsonPath("$[0].lue").value(false))
            .andExpect(jsonPath("$[1].lue").value(true));
    }

    @Test void an_invalid_announcement_goes_to_the_dead_letter_queue() {
        for (String invalide : List.of(ecarts(7, "crc rabat", 2), ecarts(7, "CRC_RABAT", 0),
                ecarts(7, "CRC_RABAT", 2).replace("DOP-2026-000043", "43"), "pas du JSON"))
            assertThatThrownBy(() -> consommateur.ecarts(message(invalide)))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(ressorts.count()).isZero();
    }
}
