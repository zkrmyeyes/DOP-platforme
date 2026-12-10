package ma.ensa.dop.auth.controller;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.auth.Role;
import ma.ensa.dop.auth.entity.User;
import ma.ensa.dop.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S48 - Comptes gérés par l'administrateur : création avec mot de passe provisoire à changer à la première
 * connexion, désactivation et réactivation, état visible dans la liste.
 */
@SpringBootTest(properties = {"dop.admin.email=admin@test.ma", "dop.admin.password=Admin12345"})
@TestPropertySource(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class ComptesAdminTests {
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;

    private static RequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("admin@test.ma").claim("role", "ADMIN"))
            .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static String champ(ResultActions r, String chemin) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), chemin);
    }

    private ResultActions creer(String json) throws Exception {
        return mvc.perform(post("/auth/users").with(admin()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions login(String email, String mdp) throws Exception {
        return mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"" + mdp + "\"}"));
    }

    private ResultActions motDePasseInitial(String jeton, String nouveau) throws Exception {
        return mvc.perform(post("/auth/mot-de-passe/initial").contentType(MediaType.APPLICATION_JSON)
            .content("{\"mfaToken\":\"" + jeton + "\",\"nouveauMotDePasse\":\"" + nouveau + "\"}"));
    }

    private static String email() { return "s48-" + SEQ.incrementAndGet() + "@test.ma"; }

    @Test
    void un_compte_cree_par_l_admin_choisit_son_mot_de_passe_a_la_premiere_connexion() throws Exception {
        String email = email();
        ResultActions creation = creer("{\"email\":\"" + email.toUpperCase() + "\",\"role\":\"AUTORITE_TUTELLE\"}")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.utilisateur.email").value(email))
            .andExpect(jsonPath("$.utilisateur.role").value("AUTORITE_TUTELLE"))
            .andExpect(jsonPath("$.utilisateur.motDePasseProvisoire").value(true))
            .andExpect(jsonPath("$.utilisateur.actif").value(true));
        String provisoire = champ(creation, "$.motDePasseProvisoire");
        assertThat(provisoire).hasSize(16).doesNotContainAnyWhitespaces();
        assertThat(users.findByEmail(email).orElseThrow().getPasswordHash()).doesNotContain(provisoire);

        // le mot de passe provisoire ne donne qu'un jeton de changement, aucun accès
        String jeton = champ(login(email, provisoire).andExpect(status().isOk())
            .andExpect(jsonPath("$.passwordChangeRequired").value(true))
            .andExpect(jsonPath("$.accessToken").doesNotExist()), "$.mfaToken");
        mvc.perform(get("/auth/users").header("Authorization", "Bearer " + jeton)).andExpect(status().isUnauthorized());
        mvc.perform(get("/auth/users").with(httpBasic(email, provisoire))).andExpect(status().isUnauthorized());

        motDePasseInitial(jeton, provisoire).andExpect(status().isBadRequest());           // doit changer
        motDePasseInitial(jeton, "court").andExpect(status().isBadRequest());
        motDePasseInitial(jeton, "Nouveau-Mot-2026").andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").isNotEmpty());
        // le jeton ne resservira pas : le mot de passe n'est plus provisoire
        motDePasseInitial(jeton, "Encore-Autre-2026").andExpect(status().isUnauthorized());
        login(email, provisoire).andExpect(status().isUnauthorized());
        login(email, "Nouveau-Mot-2026").andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void un_magistrat_cree_recoit_son_ressort_puis_doit_s_enroler_au_mfa() throws Exception {
        String email = email();
        creer("{\"email\":\"" + email + "\",\"role\":\"MAGISTRAT\"}").andExpect(status().isBadRequest());
        creer("{\"email\":\"" + email + "\",\"role\":\"DECLARANT\",\"ressort\":\"CRC_FES\"}").andExpect(status().isBadRequest());
        String provisoire = champ(creer("{\"email\":\"" + email + "\",\"role\":\"MAGISTRAT\",\"ressort\":\"CRC_FES\"}")
            .andExpect(status().isCreated()).andExpect(jsonPath("$.utilisateur.ressort").value("CRC_FES")), "$.motDePasseProvisoire");
        String jeton = champ(login(email, provisoire), "$.mfaToken");
        motDePasseInitial(jeton, "Juge-Fes-2026!").andExpect(status().isOk())
            .andExpect(jsonPath("$.mfaSetupRequired").value(true))       // S64 : enrôlement avant tout accès
            .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void creation_refusee_pour_un_email_existant_ou_par_un_autre_role() throws Exception {
        creer("{\"email\":\"admin@test.ma\",\"role\":\"DECLARANT\"}").andExpect(status().isConflict());
        creer("{\"email\":\"pas-un-email\",\"role\":\"DECLARANT\"}").andExpect(status().isBadRequest());
        mvc.perform(post("/auth/users").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email() + "\",\"role\":\"ADMIN\"}")
                .with(jwt().jwt(j -> j.subject("t@test.ma").claim("role", "AUTORITE_TUTELLE"))
                    .authorities(new SimpleGrantedAuthority("ROLE_AUTORITE_TUTELLE"))))
            .andExpect(status().isForbidden());
    }

    @Test
    void un_compte_desactive_ne_peut_plus_se_connecter_puis_est_reactive() throws Exception {
        String email = email();
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"Password123\"}")).andExpect(status().isCreated());
        Long id = users.findByEmail(email).map(User::getId).orElseThrow();

        mvc.perform(put("/auth/users/" + id + "/statut").with(admin()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"actif\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.actif").value(false));
        login(email, "Password123").andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error").value("Identifiants invalides"));          // rien n'est révélé
        mvc.perform(get("/auth/users").with(httpBasic(email, "Password123"))).andExpect(status().isUnauthorized());

        mvc.perform(put("/auth/users/" + id + "/statut").with(admin()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"actif\":true}")).andExpect(status().isOk());
        login(email, "Password123").andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    void l_admin_ne_desactive_pas_son_propre_compte_et_voit_l_etat_des_comptes() throws Exception {
        Long adminId = users.findByEmail("admin@test.ma").map(User::getId).orElseThrow();
        mvc.perform(put("/auth/users/" + adminId + "/statut").with(admin()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"actif\":false}")).andExpect(status().isConflict());
        assertThat(users.findById(adminId).orElseThrow().isActif()).isTrue();
        mvc.perform(get("/auth/users").with(admin())).andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.email=='admin@test.ma')].mfaActif").value(false))
            .andExpect(jsonPath("$[?(@.email=='admin@test.ma')].role").value(Role.ADMIN.name()));
        mvc.perform(put("/auth/users/999999/statut").with(admin()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"actif\":false}")).andExpect(status().isNotFound());
    }
}
