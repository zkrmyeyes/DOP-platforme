package ma.ensa.dop.auth.controller;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.auth.Role;
import ma.ensa.dop.auth.entity.User;
import ma.ensa.dop.auth.repository.MfaCredentialRepository;
import ma.ensa.dop.auth.repository.UserRepository;
import ma.ensa.dop.auth.service.TotpService;
import org.apache.commons.codec.binary.Base32;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S64 (NF-02) - MFA obligatoire pour les magistrats et les administrateurs : sans MFA actif, la connexion ne donne
 * qu'un jeton d'enrôlement ; l'activation du MFA termine la connexion ; le MFA ne peut pas être désactivé ;
 * un administrateur peut le réinitialiser (appareil perdu). Facultatif pour le déclarant.
 */
@SpringBootTest(properties = {"dop.admin.email=admin@test.ma", "dop.admin.password=Admin12345"})
@TestPropertySource(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
@Import(MfaFlowTests.TestClockConfig.class)
class MfaObligatoireTests {
    private static final String PWD = "Password123";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired MockMvc mvc;
    @Autowired MfaFlowTests.MutableClock clock;
    @Autowired TotpService totp;
    @Autowired UserRepository users;
    @Autowired MfaCredentialRepository creds;

    // ---------- helpers ----------

    /** Compte inscrit (déclarant) puis passé au rôle voulu, comme le ferait un administrateur. */
    private String utilisateur(Role role) throws Exception {
        String email = "s64-" + SEQ.incrementAndGet() + "@test.ma";
        mvc.perform(post("/auth/register").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"" + PWD + "\"}")).andExpect(status().isCreated());
        User u = users.findByEmail(email).orElseThrow();
        u.setRole(role);
        users.save(u);
        return email;
    }

    private ResultActions login(String email) throws Exception {
        return mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":\"" + email + "\",\"password\":\"" + PWD + "\"}"));
    }

    private static String champ(ResultActions r, String chemin) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), chemin);
    }

    private String jetonEnrolement(String email) throws Exception {
        return champ(login(email).andExpect(status().isOk()).andExpect(jsonPath("$.mfaSetupRequired").value(true)),
            "$.mfaToken");
    }

    private ResultActions enrolement(String jeton) throws Exception {
        return mvc.perform(post("/auth/mfa/enrolement").contentType(MediaType.APPLICATION_JSON)
            .content("{\"mfaToken\":\"" + jeton + "\"}"));
    }

    private ResultActions activation(String jeton, String code) throws Exception {
        return mvc.perform(post("/auth/mfa/enrolement/activation").contentType(MediaType.APPLICATION_JSON)
            .content("{\"mfaToken\":\"" + jeton + "\",\"code\":\"" + code + "\"}"));
    }

    private ResultActions verify(String jeton, String code) throws Exception {
        return mvc.perform(post("/auth/mfa/verify").contentType(MediaType.APPLICATION_JSON)
            .content("{\"mfaToken\":\"" + jeton + "\",\"code\":\"" + code + "\"}"));
    }

    private byte[] secret(ResultActions setup) throws Exception {
        return new Base32().decode(champ(setup.andExpect(status().isOk()), "$.secret"));
    }

    private String codeNow(byte[] secret) { return totp.generate(secret, clock.instant()); }

    /** Un code à 6 chiffres refusé dans les 3 fenêtres acceptées. */
    private String mauvaisCode(byte[] secret) {
        long cur = totp.stepOf(clock.instant());
        for (int i = 0; ; i++) {
            String c = "%06d".formatted(i);
            if (!c.equals(totp.generateForStep(secret, cur - 1)) && !c.equals(totp.generateForStep(secret, cur))
                && !c.equals(totp.generateForStep(secret, cur + 1))) return c;
        }
    }

    /** Enrôlement forcé complet ; renvoie le secret (le pas d'horloge est avancé : prochain code « neuf »). */
    private byte[] enroler(String email) throws Exception {
        String jeton = jetonEnrolement(email);
        byte[] secret = secret(enrolement(jeton));
        activation(jeton, codeNow(secret)).andExpect(status().isOk());
        clock.advance(Duration.ofSeconds(30));
        return secret;
    }

    /** Connexion complète (mot de passe + code) d'un compte enrôlé. */
    private String jetonAcces(String email, byte[] secret) throws Exception {
        String defi = champ(login(email).andExpect(jsonPath("$.mfaRequired").value(true)), "$.mfaToken");
        String acces = champ(verify(defi, codeNow(secret)).andExpect(status().isOk()), "$.accessToken");
        clock.advance(Duration.ofSeconds(30));
        return acces;
    }

    private Long id(String email) { return users.findByEmail(email).orElseThrow().getId(); }

    // ---------- connexion sans MFA actif ----------

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"MAGISTRAT", "ADMIN"})
    void sans_mfa_actif_un_magistrat_ou_un_admin_ne_recoit_qu_un_jeton_d_enrolement(Role role) throws Exception {
        login(utilisateur(role)).andExpect(status().isOk())
            .andExpect(jsonPath("$.mfaSetupRequired").value(true))
            .andExpect(jsonPath("$.mfaToken").isNotEmpty())
            .andExpect(jsonPath("$.expiresIn").value(600))
            .andExpect(jsonPath("$.accessToken").doesNotExist())
            .andExpect(jsonPath("$.mfaRequired").doesNotExist());
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"DECLARANT", "AUTORITE_TUTELLE"})
    void le_mfa_reste_facultatif_pour_les_autres_roles(Role role) throws Exception {
        login(utilisateur(role)).andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").isNotEmpty())
            .andExpect(jsonPath("$.mfaSetupRequired").doesNotExist());
    }

    @Test
    void un_declarant_nomme_magistrat_doit_s_enroler_a_sa_connexion_suivante() throws Exception {
        String email = utilisateur(Role.DECLARANT);
        login(email).andExpect(jsonPath("$.accessToken").isNotEmpty());
        User u = users.findByEmail(email).orElseThrow();
        u.setRole(Role.MAGISTRAT);
        users.save(u);
        login(email).andExpect(jsonPath("$.mfaSetupRequired").value(true))
            .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void mauvais_mot_de_passe_reste_un_401_sans_jeton() throws Exception {
        String email = utilisateur(Role.MAGISTRAT);
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"Mauvais12345\"}"))
            .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.mfaToken").doesNotExist());
    }

    // ---------- enrôlement forcé ----------

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"MAGISTRAT", "ADMIN"})
    void l_activation_du_mfa_termine_la_connexion_puis_le_second_facteur_est_exige(Role role) throws Exception {
        String email = utilisateur(role);
        String jeton = jetonEnrolement(email);
        String setup = enrolement(jeton).andExpect(status().isOk())
            .andExpect(jsonPath("$.otpauthUri").value(org.hamcrest.Matchers.startsWith("otpauth://totp/DOP:")))
            .andReturn().getResponse().getContentAsString();
        byte[] secret = new Base32().decode((String) JsonPath.read(setup, "$.secret"));

        // un mauvais code n'active rien : la connexion suivante exige toujours l'enrôlement
        activation(jeton, mauvaisCode(secret)).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.accessToken").doesNotExist());
        login(email).andExpect(jsonPath("$.mfaSetupRequired").value(true));

        String acces = champ(activation(jeton, codeNow(secret)).andExpect(status().isOk())
            .andExpect(jsonPath("$.tokenType").value("Bearer")), "$.accessToken");
        assertThat(creds.findByUserId(id(email)).orElseThrow().isEnabled()).isTrue();
        // le jeton porte le rôle : la liste des comptes est réservée à l'administrateur
        mvc.perform(get("/auth/users").header("Authorization", "Bearer " + acces))
            .andExpect(role == Role.ADMIN ? status().isOk() : status().isForbidden());

        clock.advance(Duration.ofSeconds(30));
        login(email).andExpect(jsonPath("$.mfaRequired").value(true))
            .andExpect(jsonPath("$.mfaSetupRequired").doesNotExist())
            .andExpect(jsonPath("$.accessToken").doesNotExist());
        jetonAcces(email, secret);
    }

    @Test
    void apres_activation_le_jeton_d_enrolement_ne_sert_plus() throws Exception {
        String email = utilisateur(Role.MAGISTRAT);
        String jeton = jetonEnrolement(email);
        byte[] secret = secret(enrolement(jeton));
        activation(jeton, codeNow(secret)).andExpect(status().isOk());
        clock.advance(Duration.ofSeconds(30));

        enrolement(jeton).andExpect(status().isConflict());                     // pas de nouveau secret
        activation(jeton, codeNow(secret)).andExpect(status().isConflict());
    }

    @Test
    void le_jeton_d_enrolement_n_ouvre_aucune_ressource() throws Exception {
        String jeton = jetonEnrolement(utilisateur(Role.ADMIN));
        mvc.perform(get("/auth/users").header("Authorization", "Bearer " + jeton)).andExpect(status().isUnauthorized());
        mvc.perform(post("/auth/mfa/setup").header("Authorization", "Bearer " + jeton))
            .andExpect(status().isUnauthorized());
        verify(jeton, "123456").andExpect(status().isUnauthorized());           // pas un jeton de défi MFA
    }

    @Test
    void seul_un_jeton_d_enrolement_permet_l_enrolement() throws Exception {
        String email = utilisateur(Role.MAGISTRAT);
        byte[] secret = enroler(email);
        String defi = champ(login(email), "$.mfaToken");                           // jeton de défi MFA
        enrolement(defi).andExpect(status().isUnauthorized());
        String acces = jetonAcces(email, secret);
        enrolement(acces).andExpect(status().isUnauthorized());
        enrolement("n.importe.quoi").andExpect(status().isUnauthorized());
        enrolement("").andExpect(status().isBadRequest());
        activation(jetonEnrolement(utilisateur(Role.ADMIN)), "12ab56").andExpect(status().isBadRequest());
    }

    // ---------- contournements ----------

    @Test
    void le_mot_de_passe_seul_en_http_basic_est_refuse_meme_avant_l_enrolement() throws Exception {
        String magistrat = utilisateur(Role.MAGISTRAT);
        mvc.perform(get("/auth/users").with(httpBasic(magistrat, PWD))).andExpect(status().isUnauthorized());
        mvc.perform(get("/auth/users").with(httpBasic("admin@test.ma", "Admin12345")))
            .andExpect(status().isUnauthorized());
        // le déclarant n'est pas concerné (authentifié, mais pas administrateur)
        mvc.perform(get("/auth/users").with(httpBasic(utilisateur(Role.DECLARANT), PWD)))
            .andExpect(status().isForbidden());
    }

    @Test
    void un_magistrat_ne_peut_pas_desactiver_son_mfa() throws Exception {
        String email = utilisateur(Role.MAGISTRAT);
        byte[] secret = enroler(email);
        String acces = jetonAcces(email, secret);
        mvc.perform(post("/auth/mfa/disable").header("Authorization", "Bearer " + acces)
                .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + codeNow(secret) + "\"}"))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("La double authentification est obligatoire pour ce rôle"));
        assertThat(creds.findByUserId(id(email)).orElseThrow().isEnabled()).isTrue();
        login(email).andExpect(jsonPath("$.mfaRequired").value(true));
    }

    // ---------- réinitialisation par l'administrateur ----------

    @Test
    void l_administrateur_reinitialise_le_mfa_d_un_magistrat_qui_doit_alors_se_reenroler() throws Exception {
        String admin = utilisateur(Role.ADMIN);
        String jetonAdmin = jetonAcces(admin, enroler(admin));
        String magistrat = utilisateur(Role.MAGISTRAT);
        byte[] secret = enroler(magistrat);
        String jetonMagistrat = jetonAcces(magistrat, secret);

        // ni le magistrat, ni un appel anonyme, ni l'administrateur sur son propre compte
        mvc.perform(delete("/auth/users/" + id(magistrat) + "/mfa").header("Authorization", "Bearer " + jetonMagistrat))
            .andExpect(status().isForbidden());
        mvc.perform(delete("/auth/users/" + id(magistrat) + "/mfa")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/auth/users/" + id(admin) + "/mfa").header("Authorization", "Bearer " + jetonAdmin))
            .andExpect(status().isConflict());
        mvc.perform(delete("/auth/users/999999/mfa").header("Authorization", "Bearer " + jetonAdmin))
            .andExpect(status().isNotFound());

        mvc.perform(delete("/auth/users/" + id(magistrat) + "/mfa").header("Authorization", "Bearer " + jetonAdmin))
            .andExpect(status().isNoContent());
        assertThat(creds.findByUserId(id(magistrat))).isEmpty();
        login(magistrat).andExpect(jsonPath("$.mfaSetupRequired").value(true))
            .andExpect(jsonPath("$.accessToken").doesNotExist());
        login(admin).andExpect(jsonPath("$.mfaRequired").value(true));        // l'administrateur reste protégé
    }
}
