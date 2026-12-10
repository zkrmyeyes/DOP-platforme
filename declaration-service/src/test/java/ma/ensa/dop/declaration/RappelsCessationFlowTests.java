package ma.ensa.dop.declaration;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.commons.parametres.ParametreLegalRepository;
import ma.ensa.dop.commons.test.HorlogeReglable;
import ma.ensa.dop.declaration.client.AssujettisClient;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import ma.ensa.dop.declaration.service.RappelEcheanceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S37 - Rappel avant l'échéance d'une déclaration de cessation encore en brouillon (S66 : date de cessation + 2 mois) :
 * le déclarant est prévenu une fois N jours avant (15 par défaut, modifiable par l'administrateur), sans que son
 * brouillon change de version. L'horloge réglable fait passer les jours (aujourd'hui : 10/12/2026).
 */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
@Import(HorlogeReglable.Config.class)
class RappelsCessationFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final String RAPPEL = "echeance.rappel";
    private static final String DELAI = "/declarations/parametres-legaux/DELAI_RAPPEL_ECHEANCE";

    @Autowired MockMvc mvc;
    @Autowired RappelEcheanceService rappels;
    @Autowired DeclarationRepository declarations;
    @Autowired ParametreLegalRepository parametres;
    @Autowired EvenementSortantRepository sortants;
    @Autowired HorlogeReglable horloge;

    @MockitoBean AssujettisClient assujettis;

    @BeforeEach void preparer() {
        horloge.regler(HorlogeReglable.DEPART);
        declarations.deleteAll();
        parametres.deleteAll();
        sortants.deleteAll();
        AgentHabilite.parDefaut(assujettis);
    }

    @AfterEach void retablirLesParametres() { parametres.deleteAll(); }

    // ---------- outils ----------

    private static RequestPostProcessor as(String role, String email) {
        return jwt().jwt(j -> j.subject(email)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
    private static RequestPostProcessor declarant(String email) { return as("DECLARANT", email); }

    /** Brouillon de cessation ; sans date de fin de fonctions si {@code fin} est null. */
    private MvcResult cessation(String email, LocalDate fin) throws Exception {
        String corps = fin == null ? "{\"type\":\"CESSATION\"}"
            : "{\"type\":\"CESSATION\",\"dateCessation\":\"" + fin + "\"}";
        return mvc.perform(post("/declarations").with(declarant(email)).contentType(JSON).content(corps))
            .andExpect(status().isCreated()).andReturn();
    }

    private static long lire(MvcResult r, String chemin) throws Exception {
        return JsonPath.<Number>read(r.getResponse().getContentAsString(), chemin).longValue();
    }

    private void deposer(String email, long id) throws Exception {
        mvc.perform(patch("/declarations/" + id + "/brouillon").with(declarant(email)).contentType(JSON)
            .content("{\"anneeReference\":2026}")).andExpect(status().isOk());
        mvc.perform(post("/declarations/" + id + "/revenus").with(declarant(email)).contentType(JSON)
                .content("{\"categorie\":\"TRAITEMENT_SALAIRE\",\"source\":\"Ministère\",\"montantAnnuel\":180000}"))
            .andExpect(status().isCreated());
        mvc.perform(post("/declarations/" + id + "/soumission").with(declarant(email)).contentType(JSON)
            .content("{\"attestationSurLHonneur\":true}")).andExpect(status().isOk());
    }

    private void le(LocalDate jour) {
        horloge.regler(jour.atTime(8, 0).atZone(HorlogeReglable.MAROC).toInstant());
    }

    private List<String> annonces(String cle) {
        return sortants.findAll().stream().filter(e -> e.getCleRoutage().equals(cle))
            .sorted(Comparator.comparing(EvenementSortant::getId)).map(EvenementSortant::getContenu).toList();
    }

    private List<String> rappelsEnvoyes(String champ) {
        return annonces(RAPPEL).stream().map(c -> JsonPath.read(c, "$." + champ).toString()).toList();
    }

    // ---------- tests ----------

    @Test void a_cessation_draft_is_reminded_once_before_its_deadline() throws Exception {
        long sara = lire(cessation("sara@test.ma", LocalDate.of(2026, 10, 20)), "$.id");   // échéance 20/12, dans 10 jours
        cessation("omar@test.ma", LocalDate.of(2026, 11, 9));                               // échéance 09/01/2027
        cessation("karim@test.ma", LocalDate.of(2026, 9, 1));                               // échéance dépassée (01/11)
        cessation("hind@test.ma", null);                                                     // pas encore d'échéance
        deposer("nadia@test.ma", lire(cessation("nadia@test.ma", LocalDate.of(2026, 10, 15)), "$.id"));   // déposée

        assertThat(rappels.envoyerRappels()).isEqualTo(1);

        String rappel = annonces(RAPPEL).get(0);
        assertThat(JsonPath.<String>read(rappel, "$.reference")).isEqualTo("cessation:" + sara + ":2026-12-20");
        assertThat(JsonPath.<String>read(rappel, "$.nature")).isEqualTo("DECLARATION_CESSATION");
        assertThat(JsonPath.<String>read(rappel, "$.destinataire")).isEqualTo("sara@test.ma");
        assertThat(JsonPath.<String>read(rappel, "$.echeance")).isEqualTo("2026-12-20");
        assertThat(JsonPath.<Number>read(rappel, "$.declarationId").longValue()).isEqualTo(sara);
        assertThat(JsonPath.<String>read(rappel, "$.emisLe")).isEqualTo(HorlogeReglable.DEPART.toString());
        assertThat(declarations.findById(sara).orElseThrow().getRappelEcheance()).hasToString("2026-12-20");

        // Trace d'audit de l'action système.
        List<String> audit = annonces("audit.declaration-service").stream()
            .filter(c -> JsonPath.<String>read(c, "$.action").equals("RAPPEL_ECHEANCE")).toList();
        assertThat(audit).singleElement().satisfies(c -> {
            assertThat(JsonPath.<String>read(c, "$.actor")).isEqualTo("systeme");
            assertThat(JsonPath.<String>read(c, "$.resource")).isEqualTo("/declarations/" + sara);
            assertThat(JsonPath.<String>read(c, "$.outcome")).isEqualTo("SUCCES");
        });

        // Une seule fois : ni plus tard le même jour (tâche planifiée), ni les jours suivants.
        rappels.rappelsPlanifies();
        assertThat(rappelsEnvoyes("destinataire")).containsExactly("sara@test.ma");
        le(LocalDate.of(2026, 12, 11));
        assertThat(rappels.envoyerRappels()).isZero();

        // Omar entre dans la fenêtre 15 jours avant son échéance du 09/01/2027 ; Karim (en retard), Hind (sans date)
        // et Nadia (déclaration déposée) ne reçoivent jamais de rappel.
        le(LocalDate.of(2026, 12, 24));
        assertThat(rappels.envoyerRappels()).isZero();
        le(LocalDate.of(2026, 12, 25));
        assertThat(rappels.envoyerRappels()).isEqualTo(1);
        le(LocalDate.of(2027, 1, 9));
        assertThat(rappels.envoyerRappels()).isZero();
        assertThat(rappelsEnvoyes("destinataire")).containsExactly("sara@test.ma", "omar@test.ma");
    }

    @Test void the_reminder_does_not_disturb_the_draft_open_in_the_declarants_tab() throws Exception {
        MvcResult cree = cessation("sara@test.ma", LocalDate.of(2026, 10, 20));
        long id = lire(cree, "$.id");
        long version = lire(cree, "$.version");

        assertThat(rappels.envoyerRappels()).isEqualTo(1);

        // La sauvegarde automatique de l'onglet ouvert avant le rappel passe toujours (pas de conflit de version).
        mvc.perform(patch("/declarations/" + id + "/brouillon").with(declarant("sara@test.ma")).contentType(JSON)
                .content("{\"version\":" + version + ",\"observations\":\"Fin de détachement\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.echeanceDepot").value("2026-12-20"));
        // Et cette sauvegarde n'efface pas le rappel déjà envoyé.
        assertThat(declarations.findById(id).orElseThrow().getRappelEcheance()).hasToString("2026-12-20");
        assertThat(rappels.envoyerRappels()).isZero();
    }

    @Test void a_corrected_end_of_duties_date_gets_its_own_reminder() throws Exception {
        long id = lire(cessation("sara@test.ma", LocalDate.of(2026, 10, 20)), "$.id");
        assertThat(rappels.envoyerRappels()).isEqualTo(1);

        // Date de fin de fonctions corrigée : nouvelle échéance (22/12/2026), rappelée à son tour.
        mvc.perform(patch("/declarations/" + id + "/brouillon").with(declarant("sara@test.ma")).contentType(JSON)
                .content("{\"dateCessation\":\"2026-10-22\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.echeanceDepot").value("2026-12-22"));
        assertThat(rappels.envoyerRappels()).isEqualTo(1);

        assertThat(rappelsEnvoyes("reference")).containsExactly(
            "cessation:" + id + ":2026-12-20", "cessation:" + id + ":2026-12-22");
    }

    @Test void the_administrator_sets_how_many_days_before_the_deadline_the_reminder_leaves() throws Exception {
        cessation("omar@test.ma", LocalDate.of(2026, 11, 9));                               // échéance dans 30 jours
        assertThat(rappels.envoyerRappels()).isZero();

        mvc.perform(put(DELAI).with(as("ADMIN", "admin@test.ma")).contentType(JSON).content("{\"valeur\":0}"))
            .andExpect(status().isBadRequest());                                             // au moins 1 jour
        mvc.perform(put(DELAI).with(declarant("omar@test.ma")).contentType(JSON).content("{\"valeur\":30}"))
            .andExpect(status().isForbidden());
        mvc.perform(put(DELAI).with(as("ADMIN", "admin@test.ma")).contentType(JSON).content("{\"valeur\":30}"))
            .andExpect(status().isOk());

        assertThat(rappels.envoyerRappels()).isEqualTo(1);
        assertThat(rappelsEnvoyes("destinataire")).containsExactly("omar@test.ma");
    }
}
