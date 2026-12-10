package ma.ensa.dop.assujettis;

import ma.ensa.dop.assujettis.amqp.ConsommateurDepots;
import ma.ensa.dop.assujettis.repository.AssujettiRepository;
import ma.ensa.dop.assujettis.repository.DepotConstateRepository;
import ma.ensa.dop.assujettis.repository.ListeImportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S47 - Indicateur de conformité : dépôts reçus de declaration-service rapprochés des assujettis. */
@SpringBootTest(properties = "dop.jwt.secret=" + AssujettisFlowTests.SECRET)
@AutoConfigureMockMvc
class ConformiteFlowTests {
    private static final String ENTETE = "cin,nom,prenom,email,fonction,organisme,date_entree_fonction,categorie,ressort\n";

    @Autowired MockMvc mvc;
    @Autowired AssujettiRepository assujettis;
    @Autowired ListeImportRepository imports;
    @Autowired DepotConstateRepository depots;
    @Autowired ConsommateurDepots consommateur;

    private static RequestPostProcessor tutelle() {
        return jwt().jwt(j -> j.subject("tutelle@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_AUTORITE_TUTELLE"));
    }

    private static void annoncer(ConsommateurDepots c, long id, String email, Instant le) {
        String json = """
            {"declarationId":%d,"numeroDepot":"DOP-2026-%06d","declarantEmail":"%s","type":"INITIALE",
             "anneeReference":2026,"soumiseLe":"%s","ressort":"CRC_RABAT"}""".formatted(id, id, email, le);
        c.recevoir(new Message(json.getBytes(StandardCharsets.UTF_8)));
    }

    @BeforeEach void preparer() throws Exception {
        assujettis.deleteAll(); imports.deleteAll(); depots.deleteAll();
        LocalDate recent = LocalDate.now().minusDays(10);           // échéance (3 mois) pas encore atteinte
        LocalDate ancien = LocalDate.now().minusYears(2);           // échéance dépassée
        mvc.perform(multipart("/assujettis/import").file(new MockMultipartFile("file", "liste.csv", "text/csv", (ENTETE
                + "AB123456,Alaoui,Sara,sara@test.ma,Chef,Ministère X," + recent + ",FONCTIONNAIRE_ETAT,CRC_RABAT\n"
                + "CD654321,Benani,Omar,omar@test.ma,Directeur,Ministère Y," + ancien + ",FONCTIONNAIRE_ETAT,CRC_RABAT\n"
                + "EF111222,Idrissi,Karim,karim@test.ma,Directeur,Ministère Z," + ancien + ",FONCTIONNAIRE_ETAT,CRC_RABAT\n")
                .getBytes(StandardCharsets.UTF_8))).with(tutelle()))
            .andExpect(status().isCreated());
    }

    @Test void each_subject_gets_a_compliance_status() throws Exception {
        Instant maintenant = Instant.now();
        annoncer(consommateur, 1, "SARA@test.ma", maintenant);                         // rapprochement sans casse
        // Karim : seul dépôt connu, antérieur à son entrée en fonction actuelle : il ne compte pas
        annoncer(consommateur, 2, "karim@test.ma", maintenant.minus(1500, ChronoUnit.DAYS));

        mvc.perform(get("/assujettis").with(tutelle()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.email=='sara@test.ma')].conformite").value("DEPOSEE"))
            .andExpect(jsonPath("$[?(@.email=='sara@test.ma')].dernierNumeroDepot").value("DOP-2026-000001"))
            .andExpect(jsonPath("$[?(@.email=='omar@test.ma')].conformite").value("EN_RETARD"))
            .andExpect(jsonPath("$[?(@.email=='omar@test.ma')].libelleConformite").value("Non déposée, délai dépassé"))
            .andExpect(jsonPath("$[?(@.email=='karim@test.ma')].conformite").value("EN_RETARD"));

        mvc.perform(get("/assujettis/conformite").with(tutelle()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(3))
            .andExpect(jsonPath("$.deposees").value(1))
            .andExpect(jsonPath("$.enAttente").value(0))
            .andExpect(jsonPath("$.enRetard").value(2))
            .andExpect(jsonPath("$.tauxDepot").value(33));
    }

    @Test void a_subject_within_the_deadline_is_pending() throws Exception {
        mvc.perform(get("/assujettis").with(tutelle()))
            .andExpect(jsonPath("$[?(@.email=='sara@test.ma')].conformite").value("EN_ATTENTE"));
        mvc.perform(get("/assujettis/conformite").with(tutelle())).andExpect(jsonPath("$.enAttente").value(1));
    }

    @Test void a_repeated_announcement_is_ignored_and_an_invalid_one_is_rejected() {
        annoncer(consommateur, 3, "omar@test.ma", Instant.now());
        annoncer(consommateur, 3, "omar@test.ma", Instant.now());
        assertThat(depots.count()).isEqualTo(1);
        assertThatThrownBy(() -> consommateur.recevoir(new Message("{\"declarationId\":4}".getBytes(StandardCharsets.UTF_8))))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThatThrownBy(() -> consommateur.recevoir(new Message("pas du json".getBytes(StandardCharsets.UTF_8))))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(depots.count()).isEqualTo(1);
    }

    @Test void only_the_supervisory_authority_sees_the_indicator() throws Exception {
        mvc.perform(get("/assujettis/conformite")
                .with(jwt().jwt(j -> j.subject("admin@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
            .andExpect(status().isForbidden());
        mvc.perform(get("/assujettis/conformite")).andExpect(status().isUnauthorized());
    }
}
