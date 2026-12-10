package ma.ensa.dop.workflow;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.commons.parametres.ParametreLegalRepository;
import ma.ensa.dop.commons.test.HorlogeReglable;
import ma.ensa.dop.workflow.amqp.ConsommateurDepots;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.EtapeDossierRepository;
import ma.ensa.dop.workflow.repository.ObservationRepository;
import ma.ensa.dop.workflow.service.MiseEnDemeureService;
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
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** S73 - Délais du contrôle modifiables par l'administrateur, appliqués aussitôt, tracés dans l'audit. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(HorlogeReglable.Config.class)
class ParametresLegauxFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final String REPONSE = "/parametres-legaux/DELAI_REPONSE_OBSERVATION";
    private static final String REGULARISATION = "/parametres-legaux/DELAI_REGULARISATION";

    @Autowired MockMvc mvc;
    @Autowired ConsommateurDepots consommateur;
    @Autowired MiseEnDemeureService controle;
    @Autowired DossierRepository dossiers;
    @Autowired EtapeDossierRepository etapes;
    @Autowired ObservationRepository observations;
    @Autowired EvenementSortantRepository sortants;
    @Autowired ParametreLegalRepository parametres;
    @Autowired HorlogeReglable horloge;

    @BeforeEach void preparer() {
        horloge.regler(HorlogeReglable.DEPART);
        observations.deleteAll();
        etapes.deleteAll();
        dossiers.deleteAll();
        sortants.deleteAll();
        parametres.deleteAll();
    }

    /** Les autres classes de test partagent le contexte et la base : délais remis à leur valeur légale. */
    @AfterEach void retablirLesDelaisLegaux() { parametres.deleteAll(); }

    private static RequestPostProcessor role(String role) {
        return jwt().jwt(j -> j.subject("admin@test.ma").claim("ressort", "CRC_RABAT"))
            .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor admin() { return role("ADMIN"); }
    private static RequestPostProcessor juge() { return role("MAGISTRAT"); }
    private static String valeur(Object v) { return "{\"valeur\":" + v + "}"; }

    private long dossierEnExamen(long declarationId) throws Exception {
        consommateur.recevoir(MessageBuilder.withBody("""
            {"declarationId":%d,"numeroDepot":"DOP-2026-%06d","declarantEmail":"sara@test.ma","type":"INITIALE",
             "anneeReference":2026,"soumiseLe":"2026-12-09T09:00:00Z","ressort":"CRC_RABAT"}"""
            .formatted(declarationId, declarationId).getBytes(StandardCharsets.UTF_8)).build());
        long id = dossiers.findByDeclarationId(declarationId).orElseThrow().getId();
        mvc.perform(post("/dossiers/" + id + "/examen").with(juge())).andExpect(status().isOk());
        return id;
    }

    @Test void every_connected_user_reads_the_delays_with_their_legal_defaults() throws Exception {
        for (String r : List.of("DECLARANT", "MAGISTRAT", "AUTORITE_TUTELLE", "ADMIN")) {
            mvc.perform(get("/parametres-legaux").with(role(r)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].code").value("DELAI_REPONSE_OBSERVATION"))
                .andExpect(jsonPath("$[0].valeur").value(60))
                .andExpect(jsonPath("$[0].defaut").value(60))
                .andExpect(jsonPath("$[0].unite").value("JOURS"))
                .andExpect(jsonPath("$[0].modifie").value(false))
                .andExpect(jsonPath("$[1].code").value("DELAI_REGULARISATION"))
                .andExpect(jsonPath("$[1].valeur").value(60))
                // S37 : rappel N jours avant l'échéance de réponse ou de régularisation
                .andExpect(jsonPath("$[?(@.code=='DELAI_RAPPEL_ECHEANCE')].valeur").value(15))
                .andExpect(jsonPath("$[?(@.code=='DELAI_RAPPEL_ECHEANCE')].unite").value("JOURS"));
        }
        mvc.perform(get("/parametres-legaux")).andExpect(status().isUnauthorized());
    }

    @Test void only_an_administrator_changes_a_delay_within_its_bounds() throws Exception {
        for (String r : List.of("DECLARANT", "MAGISTRAT", "AUTORITE_TUTELLE")) {
            mvc.perform(put(REPONSE).with(role(r)).contentType(JSON).content(valeur(30))).andExpect(status().isForbidden());
        }
        mvc.perform(put(REPONSE).with(admin()).contentType(JSON).content(valeur(366)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value(
                "Délai de réponse du déclarant à une observation : la valeur doit être comprise entre 0 et 365 jours"));
        mvc.perform(put(REPONSE).with(admin()).contentType(JSON).content(valeur(-1))).andExpect(status().isBadRequest());
        mvc.perform(put(REPONSE).with(admin()).contentType(JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(put(REPONSE).with(admin()).contentType(JSON).content(valeur("\"trente\""))).andExpect(status().isBadRequest());
        mvc.perform(put("/parametres-legaux/INCONNU").with(admin()).contentType(JSON).content(valeur(3)))
            .andExpect(status().isNotFound());

        mvc.perform(put(REPONSE).with(admin()).contentType(JSON).content(valeur(30)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.valeur").value(30))
            .andExpect(jsonPath("$.defaut").value(60))
            .andExpect(jsonPath("$.modifie").value(true))
            .andExpect(jsonPath("$.modifieLe").value("2026-12-10T10:00:00Z"));
        mvc.perform(get("/parametres-legaux").with(juge())).andExpect(jsonPath("$[0].valeur").value(30));
        assertThat(parametres.findById("DELAI_REPONSE_OBSERVATION").orElseThrow().getModifiePar()).isEqualTo("admin@test.ma");
    }

    @Test void a_change_is_traced_in_the_audit_with_the_old_and_new_values() throws Exception {
        mvc.perform(put(REPONSE).with(admin()).contentType(JSON).content(valeur(45))).andExpect(status().isOk());

        List<String> audit = sortants.findAll().stream()
            .filter(e -> e.getCleRoutage().equals("audit.workflow-service")).map(e -> e.getContenu())
            .filter(c -> JsonPath.<String>read(c, "$.action").equals("PARAMETRE_LEGAL")).toList();
        assertThat(audit).hasSize(1);
        assertThat(JsonPath.<String>read(audit.get(0), "$.actor")).isEqualTo("admin@test.ma");
        assertThat(JsonPath.<String>read(audit.get(0), "$.actorRole")).isEqualTo("ADMIN");
        assertThat(JsonPath.<String>read(audit.get(0), "$.outcome")).isEqualTo("200");
        assertThat(JsonPath.<String>read(audit.get(0), "$.details"))
            .isEqualTo("PUT /parametres-legaux/{code} : DELAI_REPONSE_OBSERVATION : 60 -> 45 jours");
    }

    @Test void the_new_response_delay_applies_to_the_next_observations_only() throws Exception {
        long avant = dossierEnExamen(43);
        mvc.perform(post("/dossiers/" + avant + "/observations").with(juge()).contentType(JSON)
            .content("{\"texte\":\"Première observation\"}")).andExpect(status().isOk());

        mvc.perform(put(REPONSE).with(admin()).contentType(JSON).content(valeur(15))).andExpect(status().isOk());
        long apres = dossierEnExamen(44);
        mvc.perform(post("/dossiers/" + apres + "/observations").with(juge()).contentType(JSON)
                .content("{\"texte\":\"Seconde observation\"}"))
            .andExpect(jsonPath("$.observations[0].delaiJours").value(15))
            .andExpect(jsonPath("$.observations[0].echeance").value("2026-12-25"));
        mvc.perform(get("/dossiers/" + avant).with(juge()))
            .andExpect(jsonPath("$.observations[0].delaiJours").value(60))
            .andExpect(jsonPath("$.observations[0].echeance").value("2027-02-08"));
    }

    @Test void the_regularisation_delay_applies_to_the_next_notice() throws Exception {
        mvc.perform(put(REPONSE).with(admin()).contentType(JSON).content(valeur(0))).andExpect(status().isOk());
        mvc.perform(put(REGULARISATION).with(admin()).contentType(JSON).content(valeur(10))).andExpect(status().isOk());
        long id = dossierEnExamen(43);
        mvc.perform(post("/dossiers/" + id + "/observations").with(juge()).contentType(JSON)
                .content("{\"texte\":\"Observation\"}"))
            .andExpect(jsonPath("$.observations[0].echeance").value("2026-12-10"));

        horloge.avancer(Duration.ofDays(1));
        assertThat(controle.verifierDelais()).isEqualTo(1);
        mvc.perform(get("/dossiers/" + id).with(juge()))
            .andExpect(jsonPath("$.statut").value("MISE_EN_DEMEURE"))
            .andExpect(jsonPath("$.observations[0].echeanceRegularisation").value("2026-12-21"));
    }
}
