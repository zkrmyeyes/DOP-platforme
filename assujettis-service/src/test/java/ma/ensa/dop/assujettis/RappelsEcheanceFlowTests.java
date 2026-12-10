package ma.ensa.dop.assujettis;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.assujettis.amqp.ConsommateurDepots;
import ma.ensa.dop.assujettis.repository.AssujettiRepository;
import ma.ensa.dop.assujettis.repository.DepotConstateRepository;
import ma.ensa.dop.assujettis.repository.ListeImportRepository;
import ma.ensa.dop.assujettis.service.RappelEcheanceService;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.commons.parametres.ParametreLegalRepository;
import ma.ensa.dop.commons.test.HorlogeReglable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S37 - Rappel avant l'échéance de la déclaration initiale : agents d'une liste validée, sans dépôt, prévenus une
 * fois N jours avant leur échéance (15 par défaut, modifiable par l'administrateur). L'horloge réglable fait passer
 * les jours (aujourd'hui : 10/12/2026).
 */
@SpringBootTest(properties = "dop.jwt.secret=" + AssujettisFlowTests.SECRET)
@AutoConfigureMockMvc
@Import(HorlogeReglable.Config.class)
class RappelsEcheanceFlowTests {
    private static final String ENTETE = "cin,nom,prenom,email,fonction,organisme,date_entree_fonction,categorie,ressort\n";
    private static final String RAPPEL = "echeance.rappel";
    /** Entrée le 20/09/2026 : échéance le 20/12/2026, dans 10 jours. */
    private static final String SARA = "AB123456,Alaoui,Sara,sara@test.ma,Cheffe,Ministère X,2026-09-20,FONCTIONNAIRE_ETAT,CRC_RABAT\n";
    /** Entrée le 09/10/2026 : échéance le 09/01/2027, dans 30 jours. */
    private static final String OMAR = "CD654321,Benani,Omar,omar@test.ma,Directeur,Ministère Y,2026-10-09,FONCTIONNAIRE_ETAT,CRC_RABAT\n";
    /** Entrée le 01/09/2026 : échéance dépassée depuis le 01/12/2026. */
    private static final String KARIM = "EF111222,Idrissi,Karim,karim@test.ma,Directeur,Ministère Z,2026-09-01,FONCTIONNAIRE_ETAT,CRC_RABAT\n";
    /** Entrée le 15/09/2026 : échéance le 15/12/2026, mais déclaration déjà déposée. */
    private static final String NADIA = "GH333444,Tazi,Nadia,nadia@test.ma,Directrice,Ministère W,2026-09-15,FONCTIONNAIRE_ETAT,CRC_RABAT\n";

    @Autowired MockMvc mvc;
    @Autowired RappelEcheanceService rappels;
    @Autowired AssujettiRepository assujettis;
    @Autowired ListeImportRepository listes;
    @Autowired DepotConstateRepository depots;
    @Autowired ParametreLegalRepository parametres;
    @Autowired EvenementSortantRepository sortants;
    @Autowired ConsommateurDepots consommateur;
    @Autowired HorlogeReglable horloge;

    @BeforeEach void preparer() {
        horloge.regler(HorlogeReglable.DEPART);
        assujettis.deleteAll();
        listes.deleteAll();
        depots.deleteAll();
        parametres.deleteAll();
        sortants.deleteAll();
    }

    @AfterEach void retablirLesParametres() { parametres.deleteAll(); }

    // ---------- outils ----------

    private static RequestPostProcessor tutelle() {
        return jwt().jwt(j -> j.subject("tutelle@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_AUTORITE_TUTELLE"));
    }

    private static RequestPostProcessor admin() {
        return jwt().jwt(j -> j.subject("admin@test.ma")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private long importer(String lignes) throws Exception {
        String json = mvc.perform(multipart("/assujettis/import").file(new MockMultipartFile("file", "liste.csv", "text/csv",
                (ENTETE + lignes).getBytes(StandardCharsets.UTF_8))).with(tutelle()))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.<Number>read(json, "$.importId").longValue();
    }

    private void valider(long liste) throws Exception {
        mvc.perform(post("/assujettis/imports/" + liste + "/validation").with(tutelle())).andExpect(status().isOk());
    }

    private void le(LocalDate jour) {
        horloge.regler(jour.atTime(8, 0).atZone(HorlogeReglable.MAROC).toInstant());
    }

    private long id(String cin) { return assujettis.findByCin(cin).orElseThrow().getId(); }

    private List<String> annonces(String cle) {
        return sortants.findAll().stream().filter(e -> e.getCleRoutage().equals(cle))
            .sorted(Comparator.comparing(EvenementSortant::getId)).map(EvenementSortant::getContenu).toList();
    }

    private List<String> destinataires() {
        return annonces(RAPPEL).stream().map(c -> JsonPath.<String>read(c, "$.destinataire")).toList();
    }

    // ---------- tests ----------

    @Test void an_agent_of_a_validated_list_is_reminded_once_before_the_deadline() throws Exception {
        valider(importer(SARA + OMAR + KARIM + NADIA));
        consommateur.recevoir(new Message("""
            {"declarationId":7,"numeroDepot":"DOP-2026-000007","declarantEmail":"nadia@test.ma","type":"INITIALE",
             "anneeReference":2026,"soumiseLe":"2026-12-01T09:00:00Z","ressort":"CRC_RABAT"}"""
            .getBytes(StandardCharsets.UTF_8)));

        assertThat(rappels.envoyerRappels()).isEqualTo(1);

        String rappel = annonces(RAPPEL).get(0);
        long sara = id("AB123456");
        assertThat(JsonPath.<String>read(rappel, "$.reference")).isEqualTo("declaration-initiale:" + sara + ":2026-12-20");
        assertThat(JsonPath.<String>read(rappel, "$.nature")).isEqualTo("DECLARATION_INITIALE");
        assertThat(JsonPath.<String>read(rappel, "$.destinataire")).isEqualTo("sara@test.ma");
        assertThat(JsonPath.<String>read(rappel, "$.echeance")).isEqualTo("2026-12-20");
        assertThat(JsonPath.<String>read(rappel, "$.emisLe")).isEqualTo(HorlogeReglable.DEPART.toString());
        assertThat(rappel).doesNotContain("AB123456").doesNotContain("Alaoui");      // ni CIN ni nom
        assertThat(assujettis.findByCin("AB123456").orElseThrow().getRappelEcheance()).hasToString("2026-12-20");

        // Trace d'audit de l'action système.
        List<String> audit = annonces("audit.assujettis-service").stream()
            .filter(c -> JsonPath.<String>read(c, "$.action").equals("RAPPEL_ECHEANCE")).toList();
        assertThat(audit).singleElement().satisfies(c -> {
            assertThat(JsonPath.<String>read(c, "$.actor")).isEqualTo("systeme");
            assertThat(JsonPath.<String>read(c, "$.resource")).isEqualTo("/assujettis/" + sara);
            assertThat(JsonPath.<String>read(c, "$.outcome")).isEqualTo("SUCCES");
        });

        // Une seule fois : ni plus tard le même jour (tâche planifiée), ni les jours suivants.
        rappels.rappelsPlanifies();
        assertThat(destinataires()).containsExactly("sara@test.ma");
        le(LocalDate.of(2026, 12, 11));
        assertThat(rappels.envoyerRappels()).isZero();

        // Omar entre dans la fenêtre 15 jours avant son échéance du 09/01/2027 ; Karim (en retard) et Nadia
        // (déclaration déposée) ne reçoivent jamais de rappel.
        le(LocalDate.of(2026, 12, 24));
        assertThat(rappels.envoyerRappels()).isZero();
        le(LocalDate.of(2026, 12, 25));
        assertThat(rappels.envoyerRappels()).isEqualTo(1);
        le(LocalDate.of(2027, 1, 9));
        assertThat(rappels.envoyerRappels()).isZero();
        assertThat(destinataires()).containsExactly("sara@test.ma", "omar@test.ma");
    }

    @Test void agents_of_a_draft_list_are_reminded_once_the_list_is_validated() throws Exception {
        long liste = importer(SARA);
        assertThat(rappels.envoyerRappels()).isZero();

        le(LocalDate.of(2026, 12, 12));
        valider(liste);
        assertThat(rappels.envoyerRappels()).isEqualTo(1);
        assertThat(destinataires()).containsExactly("sara@test.ma");
    }

    @Test void the_administrator_sets_how_many_days_before_the_deadline_the_reminder_leaves() throws Exception {
        valider(importer(OMAR));
        assertThat(rappels.envoyerRappels()).isZero();

        String delai = "/assujettis/parametres-legaux/DELAI_RAPPEL_ECHEANCE";
        mvc.perform(put(delai).with(admin()).contentType(MediaType.APPLICATION_JSON).content("{\"valeur\":0}"))
            .andExpect(status().isBadRequest());                                    // au moins 1 jour
        mvc.perform(put(delai).with(tutelle()).contentType(MediaType.APPLICATION_JSON).content("{\"valeur\":30}"))
            .andExpect(status().isForbidden());
        mvc.perform(put(delai).with(admin()).contentType(MediaType.APPLICATION_JSON).content("{\"valeur\":30}"))
            .andExpect(status().isOk());

        assertThat(rappels.envoyerRappels()).isEqualTo(1);
        assertThat(destinataires()).containsExactly("omar@test.ma");
    }

    @Test void a_recalculated_deadline_gets_its_own_reminder() throws Exception {
        valider(importer(SARA));
        assertThat(rappels.envoyerRappels()).isEqualTo(1);

        // Liste corrigée : nouvelle date d'entrée, donc nouvelle échéance (22/12/2026), rappelée une fois validée.
        long corrigee = importer(SARA.replace("2026-09-20", "2026-09-22"));
        assertThat(rappels.envoyerRappels()).isZero();
        valider(corrigee);
        assertThat(rappels.envoyerRappels()).isEqualTo(1);

        assertThat(annonces(RAPPEL)).extracting(c -> JsonPath.<String>read(c, "$.reference")).containsExactly(
            "declaration-initiale:" + id("AB123456") + ":2026-12-20",
            "declaration-initiale:" + id("AB123456") + ":2026-12-22");
    }
}
