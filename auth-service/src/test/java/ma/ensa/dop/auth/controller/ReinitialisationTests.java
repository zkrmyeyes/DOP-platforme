package ma.ensa.dop.auth.controller;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S68 - Désactivation, réinitialisation du mot de passe par lien à durée limitée (usage unique) ou par
 * l'administrateur (mot de passe provisoire qui expire), et traçabilité de ces actions dans l'audit.
 */
@SpringBootTest(properties = {"dop.admin.email=admin@test.ma", "dop.admin.password=Admin12345"})
@TestPropertySource(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class ReinitialisationTests {
    private static final String PWD = "Password123";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @TestConfiguration
    static class Horloge {
        @Bean @Primary
        MfaFlowTests.MutableClock horlogeReinitialisation() { return new MfaFlowTests.MutableClock(Instant.parse("2026-12-10T08:00:00Z")); }
    }

    @Autowired MockMvc mvc;
    @Autowired MfaFlowTests.MutableClock clock;
    @Autowired EvenementSortantRepository sortants;

    @BeforeEach void vider() { sortants.deleteAll(); }

    private static RequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("admin@test.ma").claim("role", "ADMIN"))
            .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private String inscrire() throws Exception {
        String email = "s68-" + SEQ.incrementAndGet() + "@test.ma";
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"" + PWD + "\"}")).andExpect(status().isCreated());
        return email;
    }

    private long idDe(String email) throws Exception {
        String liste = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/auth/users")
            .with(admin())).andReturn().getResponse().getContentAsString();
        List<Integer> ids = JsonPath.read(liste, "$[?(@.email == '" + email + "')].id");
        return ids.get(0);
    }

    private ResultActions login(String email, String mdp) throws Exception {
        return mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"" + mdp + "\"}"));
    }

    private ResultActions oubli(String email) throws Exception {
        return mvc.perform(post("/auth/mot-de-passe/oubli").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\"}"));
    }

    private ResultActions reinitialiser(String jeton, String nouveau) throws Exception {
        return mvc.perform(post("/auth/mot-de-passe/reinitialisation").contentType(MediaType.APPLICATION_JSON)
            .content("{\"jeton\":\"" + jeton + "\",\"nouveauMotDePasse\":\"" + nouveau + "\"}"));
    }

    private List<EvenementSortant> liens() {
        return sortants.findAll().stream().filter(e -> e.getCleRoutage().equals("compte.reinitialisation.demandee")).toList();
    }

    private List<String> audit() {
        return sortants.findAll().stream().filter(e -> e.getCleRoutage().equals("audit.auth-service"))
            .map(EvenementSortant::getContenu).toList();
    }

    @Test void a_reset_link_works_once_and_never_reveals_whether_the_account_exists() throws Exception {
        String email = inscrire();
        oubli("inconnu@test.ma").andExpect(status().isAccepted());
        assertThat(liens()).isEmpty();

        oubli(email.toUpperCase()).andExpect(status().isAccepted());
        assertThat(liens()).hasSize(1);
        String annonce = liens().get(0).getContenu();
        assertThat((String) JsonPath.read(annonce, "$.email")).isEqualTo(email);
        String jeton = JsonPath.read(annonce, "$.jeton");
        assertThat(jeton).hasSizeGreaterThanOrEqualTo(43);
        assertThat(Instant.parse(JsonPath.read(annonce, "$.expireLe"))).isEqualTo(clock.instant().plus(Duration.ofMinutes(30)));

        reinitialiser(jeton, PWD).andExpect(status().isBadRequest());               // identique à l'ancien
        reinitialiser(jeton, "Nouveau2026!").andExpect(status().isNoContent());
        login(email, PWD).andExpect(status().isUnauthorized());
        login(email, "Nouveau2026!").andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").exists());
        reinitialiser(jeton, "Encore2026!").andExpect(status().isBadRequest())   // usage unique
            .andExpect(jsonPath("$.error").value("Lien de réinitialisation invalide ou expiré. Faites une nouvelle demande."));
        reinitialiser("x".repeat(43), "Encore2026!").andExpect(status().isBadRequest());

        // demandes et réinitialisation tracées dans l'audit, avec l'identifiant du compte et jamais le jeton
        assertThat(audit()).anySatisfy(a -> assertThat(a).contains("MOT_DE_PASSE_OUBLIE").contains("compte " + idDe(email)))
            .anySatisfy(a -> assertThat(a).contains("REINITIALISATION_MOT_DE_PASSE"))
            .noneSatisfy(a -> assertThat(a).contains(jeton));
    }

    @Test void a_link_expires_and_a_new_request_cancels_the_previous_one() throws Exception {
        String email = inscrire();
        oubli(email).andExpect(status().isAccepted());
        oubli(email).andExpect(status().isAccepted());               // moins de 2 min : pas de second courriel
        assertThat(liens()).hasSize(1);
        String premier = JsonPath.read(liens().get(0).getContenu(), "$.jeton");

        clock.advance(Duration.ofMinutes(3));
        oubli(email).andExpect(status().isAccepted());
        assertThat(liens()).hasSize(2);
        String second = JsonPath.read(liens().get(1).getContenu(), "$.jeton");
        reinitialiser(premier, "Nouveau2026!").andExpect(status().isBadRequest());   // annulé par la nouvelle demande

        clock.advance(Duration.ofMinutes(31));
        reinitialiser(second, "Nouveau2026!").andExpect(status().isBadRequest());    // expiré
        login(email, PWD).andExpect(status().isOk());
    }

    @Test void a_deactivated_account_gets_no_link_and_cannot_log_in() throws Exception {
        String email = inscrire();
        long id = idDe(email);
        mvc.perform(put("/auth/users/" + id + "/statut").with(admin()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"actif\":false}")).andExpect(status().isOk());
        login(email, PWD).andExpect(status().isUnauthorized());
        oubli(email).andExpect(status().isAccepted());
        assertThat(liens()).isEmpty();
        assertThat(audit()).anySatisfy(a -> assertThat(a).contains("STATUT_COMPTE").contains("compte " + id + ", actif=false")
            .contains("admin@test.ma"));
    }

    @Test void the_admin_resets_a_password_with_a_provisional_one_that_expires() throws Exception {
        String email = inscrire();
        long id = idDe(email);
        String reponse = mvc.perform(put("/auth/users/" + id + "/mot-de-passe").with(admin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.utilisateur.motDePasseProvisoire").value(true))
            .andReturn().getResponse().getContentAsString();
        String provisoire = JsonPath.read(reponse, "$.motDePasseProvisoire");

        login(email, PWD).andExpect(status().isUnauthorized());
        login(email, provisoire).andExpect(status().isOk()).andExpect(jsonPath("$.passwordChangeRequired").value(true));

        clock.advance(Duration.ofHours(73));
        login(email, provisoire).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.startsWith("Mot de passe provisoire expiré")));
        assertThat(audit()).anySatisfy(a -> assertThat(a).contains("REINITIALISATION_MOT_DE_PASSE").contains("compte " + id));
    }

    @Test void the_admin_cannot_reset_their_own_password_and_others_cannot_reset_at_all() throws Exception {
        long idAdmin = idDe("admin@test.ma");
        mvc.perform(put("/auth/users/" + idAdmin + "/mot-de-passe").with(admin())).andExpect(status().isConflict());
        mvc.perform(put("/auth/users/" + idAdmin + "/mot-de-passe")
            .with(jwt().jwt(j -> j.subject("x@test.ma").claim("role", "DECLARANT"))
                .authorities(new SimpleGrantedAuthority("ROLE_DECLARANT"))))
            .andExpect(status().isForbidden());
        mvc.perform(put("/auth/users/999999/mot-de-passe").with(admin())).andExpect(status().isNotFound());
    }
}
