package ma.ensa.dop.workflow;

import com.jayway.jsonpath.JsonPath;
import ma.ensa.dop.commons.evenements.EvenementSortant;
import ma.ensa.dop.commons.evenements.EvenementSortantRepository;
import ma.ensa.dop.workflow.amqp.ConsommateurDepots;
import ma.ensa.dop.workflow.entity.Rapprochement;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.SourceAdministration;
import ma.ensa.dop.workflow.repository.DecisionEcartRepository;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.EcartRepository;
import ma.ensa.dop.workflow.repository.EtapeDossierRepository;
import ma.ensa.dop.workflow.repository.ObservationRepository;
import ma.ensa.dop.workflow.repository.RapprochementRepository;
import ma.ensa.dop.workflow.service.RapprochementsDossiers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * S31 (résultat du rapprochement déposé par reconciliation-service), S32 (rattachement au dossier, annonce aux
 * magistrats du ressort, détail des écarts) et S33 (faux positif ou confirmé, historique des décisions).
 */
@SpringBootTest
@AutoConfigureMockMvc
class RapprochementFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final String CLE_ECARTS = "rapprochement.ecarts-detectes";

    @Autowired MockMvc mvc;
    @Autowired ConsommateurDepots consommateur;
    @Autowired RapprochementsDossiers lien;
    @Autowired DossierRepository dossiers;
    @Autowired EtapeDossierRepository etapes;
    @Autowired ObservationRepository observations;
    @Autowired RapprochementRepository rapprochements;
    @Autowired EcartRepository ecarts;
    @Autowired DecisionEcartRepository decisions;
    @Autowired EvenementSortantRepository sortants;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void preparer() {
        decisions.deleteAll();
        ecarts.deleteAll();
        rapprochements.deleteAll();
        observations.deleteAll();
        etapes.deleteAll();
        dossiers.deleteAll();
        sortants.deleteAll();
    }

    // ---------- outils ----------

    private long recevoirDepot(long declarationId, String ressort) {
        String annonce = """
            {"declarationId":%d,"numeroDepot":"DOP-2026-%06d","declarantEmail":"agent@test.ma",
             "type":"INITIALE","anneeReference":2026,"soumiseLe":"2026-12-10T09:59:58Z",
             "categorieAssujetti":"FONCTIONNAIRE_ETAT","ressort":"%s"}""".formatted(declarationId, declarationId, ressort);
        consommateur.recevoir(MessageBuilder.withBody(annonce.getBytes(StandardCharsets.UTF_8))
            .setMessageId("evt-" + declarationId).build());
        return dossiers.findByDeclarationId(declarationId).orElseThrow().getId();
    }

    private static String resultat(long declarationId, String ressort, String... ecarts) {
        return """
            {"declarationId":%d,"numeroDepot":"DOP-2026-%06d","ressort":"%s","sources":["DGI","ANCFCC","NARSA"],
             "ecarts":[%s]}""".formatted(declarationId, declarationId, ressort, String.join(",", ecarts));
    }

    private static final String TERRAIN = """
        {"source":"ANCFCC","type":"BIEN_IMMOBILIER_NON_DECLARE","correspondance":"CIN","reference":"TF 48213/07",
         "detail":"Terrain de 450 m² à Témara, acquis en 2024 ; aucun bien de cette superficie déclaré"}""";
    private static final String VOITURE = """
        {"source":"NARSA","type":"VEHICULE_NON_DECLARE","correspondance":"NOM","reference":"12345-A-6",
         "detail":"Véhicule Dacia Duster immatriculé en 2025 au nom de l'agent (sans CIN sur la carte grise)"}""";

    private static RequestPostProcessor reconciliation() {
        return httpBasic("reconciliation-service", "mot-de-passe-de-test-rapprochement");
    }

    private MvcResult deposer(String corps) throws Exception {
        return mvc.perform(post("/interne/rapprochements").with(reconciliation()).contentType(JSON).content(corps))
            .andReturn();
    }

    private static RequestPostProcessor magistrat(String ressort) {
        return jwt().jwt(j -> j.subject("Juge@Test.ma").claim("ressort", ressort))
            .authorities(new SimpleGrantedAuthority("ROLE_MAGISTRAT"));
    }
    private static RequestPostProcessor rabat() { return magistrat("CRC_RABAT"); }

    private List<EvenementSortant> annonces() {
        return sortants.findAll().stream().filter(e -> e.getCleRoutage().equals(CLE_ECARTS)).toList();
    }

    private List<String> libellesHistorique(long dossierId) {
        return etapes.findByDossierIdOrderBySurvenueLeAscIdAsc(dossierId).stream().map(e -> e.getLibelle()).toList();
    }

    private static String decision(String decision, String motif) {
        return "{\"decision\":\"" + decision + "\",\"motif\":\"" + motif + "\"}";
    }

    private List<Number> idsEcarts(long dossierId) throws Exception {
        String json = mvc.perform(get("/dossiers/" + dossierId + "/rapprochement").with(rabat()))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(json, "$.ecarts[*].id");
    }

    // ---------- S31 : résultat déposé par reconciliation-service ----------

    @Test void a_result_for_an_open_case_is_attached_once_and_the_magistrates_are_told_without_any_content() throws Exception {
        long dossierId = recevoirDepot(43, "CRC_RABAT");

        mvc.perform(post("/interne/rapprochements").with(reconciliation()).contentType(JSON)
                .content(resultat(43, "CRC_RABAT", TERRAIN, VOITURE)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.declarationId").value(43))
            .andExpect(jsonPath("$.nombreEcarts").value(2))
            .andExpect(jsonPath("$.dejaRecu").value(false))
            .andExpect(jsonPath("$.dossierId").value(dossierId));

        // envoi rejoué (réponse perdue) : sans effet
        mvc.perform(post("/interne/rapprochements").with(reconciliation()).contentType(JSON)
                .content(resultat(43, "CRC_RABAT", TERRAIN)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.dejaRecu").value(true))
            .andExpect(jsonPath("$.nombreEcarts").value(2));

        assertThat(libellesHistorique(dossierId))
            .containsExactly("Dossier ouvert à la réception du dépôt DOP-2026-000043, affecté à : "
                + Ressort.CRC_RABAT.libelle(), "Rapprochement avec les administrations (DGI, ANCFCC, NARSA) : 2 écarts à examiner");
        List<EvenementSortant> annonces = annonces();
        assertThat(annonces).hasSize(1);
        String contenu = annonces.get(0).getContenu();
        assertThat(JsonPath.<Integer>read(contenu, "$.dossierId")).isEqualTo((int) dossierId);
        assertThat(JsonPath.<String>read(contenu, "$.numeroDepot")).isEqualTo("DOP-2026-000043");
        assertThat(JsonPath.<String>read(contenu, "$.ressort")).isEqualTo("CRC_RABAT");
        assertThat(JsonPath.<Integer>read(contenu, "$.nombreEcarts")).isEqualTo(2);
        assertThat(contenu).doesNotContain("48213", "Témara", "Dacia", "agent@test.ma");

        // références et détails chiffrés au repos (S53)
        List<String> enBase = jdbc.queryForList("select reference || ' ' || detail from ecarts", String.class);
        assertThat(enBase).hasSize(2).allSatisfy(v -> assertThat(v).doesNotContain("48213", "Témara", "Dacia"));
    }

    @Test void a_result_received_before_the_deposit_is_attached_when_the_case_opens() throws Exception {
        MvcResult r = deposer(resultat(44, "CRC_RABAT", VOITURE));
        assertThat(r.getResponse().getStatus()).isEqualTo(201);
        assertThat(JsonPath.<Object>read(r.getResponse().getContentAsString(), "$.dossierId")).isNull();
        assertThat(annonces()).isEmpty();

        long dossierId = recevoirDepot(44, "CRC_RABAT");

        assertThat(libellesHistorique(dossierId)).last()
            .isEqualTo("Rapprochement avec les administrations (DGI, ANCFCC, NARSA) : 1 écart à examiner");
        assertThat(annonces()).hasSize(1);
        assertThat(lien.rattacherEnAttente()).isZero();
    }

    @Test void a_result_without_discrepancy_is_noted_in_the_history_without_notifying_anyone() throws Exception {
        long dossierId = recevoirDepot(45, "CRC_RABAT");
        assertThat(deposer(resultat(45, "CRC_RABAT")).getResponse().getStatus()).isEqualTo(201);

        assertThat(libellesHistorique(dossierId)).last()
            .isEqualTo("Rapprochement avec les administrations (DGI, ANCFCC, NARSA) : aucun écart");
        assertThat(annonces()).isEmpty();
        mvc.perform(get("/dossiers").with(rabat()))
            .andExpect(jsonPath("$.dossiers[0].ecartsAExaminer").value(0));
    }

    @Test void the_catch_up_task_attaches_a_result_that_crossed_the_opening_of_its_case() {
        long dossierId = recevoirDepot(46, "CRC_RABAT");
        // résultat enregistré sans voir le dossier (les deux transactions se sont croisées)
        rapprochements.save(new Rapprochement(46L, "DOP-2026-000046", Ressort.CRC_RABAT,
            List.of(SourceAdministration.DGI), Instant.parse("2026-12-10T10:00:00Z")));

        assertThat(lien.rattacherEnAttente()).isEqualTo(1);
        assertThat(lien.rattacherEnAttente()).isZero();
        assertThat(libellesHistorique(dossierId)).last()
            .isEqualTo("Rapprochement avec les administrations (DGI) : aucun écart");
    }

    @Test void invalid_results_are_refused() throws Exception {
        // écart attribué à une administration non interrogée
        String horsSources = """
            {"declarationId":47,"numeroDepot":"DOP-2026-000047","ressort":"CRC_RABAT","sources":["DGI"],"ecarts":[%s]}"""
            .formatted(TERRAIN);
        mvc.perform(post("/interne/rapprochements").with(reconciliation()).contentType(JSON).content(horsSources))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champ").value("ecarts"));
        mvc.perform(post("/interne/rapprochements").with(reconciliation()).contentType(JSON)
                .content(resultat(47, "CRC_ATLANTIDE")))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/interne/rapprochements").with(reconciliation()).contentType(JSON)
                .content(resultat(47, "CRC_RABAT").replace("DOP-2026-000047", "X")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details.numeroDepot").exists());
        mvc.perform(post("/interne/rapprochements").with(reconciliation()).contentType(JSON)
                .content(resultat(47, "CRC_RABAT", TERRAIN.replace("TF 48213/07", " "))))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/interne/rapprochements").with(httpBasic("reconciliation-service", "mauvais-mot-de-passe-123"))
                .contentType(JSON).content(resultat(47, "CRC_RABAT")))
            .andExpect(status().isUnauthorized());
        assertThat(rapprochements.count()).isZero();
    }

    // ---------- S32 : le magistrat lit le rapprochement ----------

    @Test void the_magistrate_of_the_jurisdiction_reads_the_discrepancies_in_detail() throws Exception {
        long dossierId = recevoirDepot(48, "CRC_RABAT");
        long sansResultat = recevoirDepot(49, "CRC_RABAT");

        mvc.perform(get("/dossiers/" + dossierId + "/rapprochement").with(rabat()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.effectue").value(false))
            .andExpect(jsonPath("$.ecarts.length()").value(0));

        deposer(resultat(48, "CRC_RABAT", TERRAIN, VOITURE));

        mvc.perform(get("/dossiers/" + dossierId + "/rapprochement").with(rabat()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.effectue").value(true))
            .andExpect(jsonPath("$.effectueLe").exists())
            .andExpect(jsonPath("$.sources[*].code").value(contains("DGI", "ANCFCC", "NARSA")))
            .andExpect(jsonPath("$.sources[1].libelle").value("Agence nationale de la conservation foncière"))
            .andExpect(jsonPath("$.nombreEcarts").value(2))
            .andExpect(jsonPath("$.aExaminer").value(2))
            .andExpect(jsonPath("$.ecarts[0].source").value("ANCFCC"))
            .andExpect(jsonPath("$.ecarts[0].type").value("BIEN_IMMOBILIER_NON_DECLARE"))
            .andExpect(jsonPath("$.ecarts[0].libelleType").value("Bien immobilier non déclaré"))
            .andExpect(jsonPath("$.ecarts[0].reference").value("TF 48213/07"))
            .andExpect(jsonPath("$.ecarts[0].detail").value(containsString("450 m²")))
            .andExpect(jsonPath("$.ecarts[0].statut").value("A_EXAMINER"))
            .andExpect(jsonPath("$.ecarts[0].decisions.length()").value(0))
            .andExpect(jsonPath("$.ecarts[1].correspondance").value("NOM"))
            .andExpect(jsonPath("$.ecarts[1].libelleCorrespondance").value("Par le nom seul (homonymie possible)"));

        // liste des dossiers : écarts à examiner (null = rapprochement pas encore reçu)
        mvc.perform(get("/dossiers").with(rabat()))
            .andExpect(jsonPath("$.dossiers[?(@.id == " + dossierId + ")].ecartsAExaminer").value(hasItem(2)))
            .andExpect(jsonPath("$.dossiers[?(@.id == " + sansResultat + ")].ecartsAExaminer").value(hasItem(nullValue())));

        // ABAC : un magistrat d'un autre ressort ne voit pas le dossier
        mvc.perform(get("/dossiers/" + dossierId + "/rapprochement").with(magistrat("CRC_FES")))
            .andExpect(status().isNotFound());
    }

    // ---------- S33 : faux positif ou confirmé ----------

    @Test void the_magistrate_qualifies_each_discrepancy_and_every_decision_is_kept() throws Exception {
        long dossierId = recevoirDepot(50, "CRC_RABAT");
        deposer(resultat(50, "CRC_RABAT", TERRAIN, VOITURE));
        List<Number> ids = idsEcarts(dossierId);
        long voiture = ids.get(1).longValue();
        String chemin = "/dossiers/" + dossierId + "/ecarts/" + voiture + "/decision";

        // examen pas encore ouvert
        mvc.perform(post(chemin).with(rabat()).contentType(JSON).content(decision("FAUX_POSITIF", "Homonyme")))
            .andExpect(status().isConflict());
        mvc.perform(post("/dossiers/" + dossierId + "/examen").with(rabat())).andExpect(status().isOk());

        mvc.perform(post(chemin).with(rabat()).contentType(JSON)
                .content(decision("FAUX_POSITIF", "Homonyme : la carte grise porte un autre CIN")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.aExaminer").value(1))
            .andExpect(jsonPath("$.ecarts[1].statut").value("FAUX_POSITIF"))
            .andExpect(jsonPath("$.ecarts[1].libelleStatut").value("Faux positif"))
            .andExpect(jsonPath("$.ecarts[1].decidePar").value("juge@test.ma"))
            .andExpect(jsonPath("$.ecarts[1].decisions.length()").value(1))
            .andExpect(jsonPath("$.ecarts[1].decisions[0].motif").value("Homonyme : la carte grise porte un autre CIN"));

        // décision revue : les deux restent dans l'historique de l'écart
        mvc.perform(post(chemin).with(rabat()).contentType(JSON)
                .content(decision("CONFIRME", "Le déclarant a reconnu le véhicule dans sa réponse")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.ecarts[1].statut").value("CONFIRME"))
            .andExpect(jsonPath("$.ecarts[1].decisions[*].decision").value(contains("FAUX_POSITIF", "CONFIRME")));

        assertThat(libellesHistorique(dossierId)).contains(
            "Écart n° " + voiture + " (Véhicule non déclaré, NARSA) : faux positif",
            "Écart n° " + voiture + " (Véhicule non déclaré, NARSA) : confirmé");
        // motifs chiffrés au repos, absents de l'historique du dossier
        assertThat(jdbc.queryForList("select motif from decisions_ecart", String.class))
            .hasSize(2).allSatisfy(m -> assertThat(m).doesNotContain("Homonyme", "véhicule"));
        assertThat(libellesHistorique(dossierId)).noneMatch(l -> l.contains("Homonyme"));
        // décisions tracées dans le journal d'audit (S67)
        List<String> actions = sortants.findAll().stream().filter(e -> e.getCleRoutage().equals("audit.workflow-service"))
            .map(e -> JsonPath.<String>read(e.getContenu(), "$.action")).toList();
        assertThat(actions).contains("DECISION_ECART", "RAPPROCHEMENT");

        mvc.perform(get("/dossiers").with(rabat()))
            .andExpect(jsonPath("$.dossiers[0].ecartsAExaminer").value(1));
    }

    @Test void qualifying_is_refused_when_the_request_or_the_case_does_not_allow_it() throws Exception {
        long dossierId = recevoirDepot(51, "CRC_RABAT");
        long autre = recevoirDepot(52, "CRC_RABAT");
        deposer(resultat(51, "CRC_RABAT", TERRAIN));
        deposer(resultat(52, "CRC_RABAT", VOITURE));
        long ecart = idsEcarts(dossierId).get(0).longValue();
        long ecartAutre = idsEcarts(autre).get(0).longValue();
        mvc.perform(post("/dossiers/" + dossierId + "/examen").with(rabat())).andExpect(status().isOk());
        String chemin = "/dossiers/" + dossierId + "/ecarts/" + ecart + "/decision";

        mvc.perform(post(chemin).with(rabat()).contentType(JSON).content(decision("A_EXAMINER", "Retour en arrière")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champ").value("decision"));
        mvc.perform(post(chemin).with(rabat()).contentType(JSON).content(decision("ANNULE", "Inconnu")))
            .andExpect(status().isBadRequest());
        mvc.perform(post(chemin).with(rabat()).contentType(JSON).content(decision("CONFIRME", "  ")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.details.motif").exists());
        mvc.perform(post(chemin).with(rabat()).contentType(JSON).content(decision("CONFIRME", "x".repeat(1001))))
            .andExpect(status().isBadRequest());
        // écart d'un autre dossier, autre ressort : introuvable
        mvc.perform(post("/dossiers/" + dossierId + "/ecarts/" + ecartAutre + "/decision").with(rabat())
                .contentType(JSON).content(decision("CONFIRME", "Bien confirmé")))
            .andExpect(status().isNotFound());
        mvc.perform(post(chemin).with(magistrat("CRC_FES")).contentType(JSON).content(decision("CONFIRME", "Bien confirmé")))
            .andExpect(status().isNotFound());

        // dossier clôturé : plus aucune décision
        mvc.perform(post("/dossiers/" + dossierId + "/cloture").with(rabat()).contentType(JSON)
                .content("{\"motif\":\"Examen terminé\"}"))
            .andExpect(status().isOk());
        mvc.perform(post(chemin).with(rabat()).contentType(JSON).content(decision("CONFIRME", "Bien confirmé")))
            .andExpect(status().isConflict());
        assertThat(decisions.count()).isZero();
    }
}
