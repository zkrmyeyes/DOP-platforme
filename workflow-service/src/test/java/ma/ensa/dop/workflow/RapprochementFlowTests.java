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
import java.util.Map;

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
 * magistrats du ressort, détail des écarts), S33 (faux positif ou confirmé, historique des décisions), S34 à S36
 * (score de risque reçu avec le résultat, dossiers triés par risque, facteurs principaux du score).
 */
@SpringBootTest
@AutoConfigureMockMvc
class RapprochementFlowTests {
    private static final MediaType JSON = MediaType.APPLICATION_JSON;
    private static final String CLE_ECARTS = "rapprochement.ecarts-detectes";
    /** Les seuls champs d'une annonce aux magistrats (S32) : aucun bien, revenu, agent, score ni facteur. */
    private static final String[] CHAMPS_ANNONCE =
        {"dossierId", "declarationId", "numeroDepot", "ressort", "nombreEcarts", "detectesLe"};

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

    /** S34 - Résultat accompagné d'un score de risque (facteurs : JSON, du plus fort au plus faible). */
    private static String resultatNote(long declarationId, int score, String niveau, String facteurs, String... ecarts) {
        return resultat(declarationId, "CRC_RABAT", ecarts).replaceFirst("}\\s*$",
            ",\"risque\":{\"score\":" + score + ",\"niveau\":\"" + niveau + "\",\"modele\":\"dop-risque-1\","
                + "\"facteurs\":[" + facteurs + "]}}");
    }

    private static String facteur(String code, String valeur, int part) {
        return "{\"code\":\"" + code + "\",\"valeur\":" + valeur + ",\"part\":" + part + "}";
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

    /**
     * Contenu d'une annonce sans son horodatage : ses chiffres (nanosecondes comprises) changent à chaque exécution et
     * pourraient contenir par hasard une valeur cherchée, comme le score 82.
     */
    private static String sansHorodatage(String contenu) {
        return contenu.replaceAll("\"detectesLe\":\"[^\"]*\"", "");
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
        assertThat(JsonPath.<Map<String, Object>>read(contenu, "$")).containsOnlyKeys(CHAMPS_ANNONCE);
        assertThat(sansHorodatage(contenu)).doesNotContain("48213", "Témara", "Dacia", "agent@test.ma");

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

    // ---------- S34 à S36 : score de risque ----------

    @Test void the_risk_score_comes_with_the_result_and_is_shown_with_its_main_factors() throws Exception {
        long dossierId = recevoirDepot(60, "CRC_RABAT");
        mvc.perform(post("/interne/rapprochements").with(reconciliation()).contentType(JSON)
                .content(resultatNote(60, 82, "ELEVE", String.join(",", facteur("ECARTS_IMMOBILIERS", "1.0", 55),
                    facteur("PROGRESSION_PATRIMOINE", "3.4", 30), facteur("DEPOT_HORS_DELAI", "1.0", 15)), TERRAIN)))
            .andExpect(status().isCreated());

        mvc.perform(get("/dossiers/" + dossierId + "/rapprochement").with(rabat()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.risque.score").value(82))
            .andExpect(jsonPath("$.risque.niveau").value("ELEVE"))
            .andExpect(jsonPath("$.risque.libelleNiveau").value("Élevé"))
            .andExpect(jsonPath("$.risque.modele").value("dop-risque-1"))
            .andExpect(jsonPath("$.risque.facteurs[*].code").value(contains("ECARTS_IMMOBILIERS",
                "PROGRESSION_PATRIMOINE", "DEPOT_HORS_DELAI")))
            .andExpect(jsonPath("$.risque.facteurs[0].libelle")
                .value("Titres fonciers connus de l'ANCFCC et absents de la déclaration"))
            .andExpect(jsonPath("$.risque.facteurs[1].valeur").value(3.4))
            .andExpect(jsonPath("$.risque.facteurs[1].part").value(30));
        mvc.perform(get("/dossiers").with(rabat()))
            .andExpect(jsonPath("$.dossiers[0].scoreRisque").value(82))
            .andExpect(jsonPath("$.dossiers[0].niveauRisque").value("ELEVE"));

        assertThat(libellesHistorique(dossierId)).last().isEqualTo(
            "Rapprochement avec les administrations (DGI, ANCFCC, NARSA) : 1 écart à examiner ; score de risque 82/100 (élevé)");
        // score en clair (tri des dossiers), facteurs chiffrés au repos (S53)
        assertThat(jdbc.queryForObject("select score_risque from rapprochements", Integer.class)).isEqualTo(82);
        assertThat(jdbc.queryForObject("select facteurs_risque from rapprochements", String.class))
            .startsWith("v1:").doesNotContain("PROGRESSION", "3.40");
        // l'annonce aux magistrats (S32) reste sans contenu : ni score ni facteur
        assertThat(annonces()).hasSize(1).allSatisfy(a -> {
            assertThat(JsonPath.<Map<String, Object>>read(a.getContenu(), "$")).containsOnlyKeys(CHAMPS_ANNONCE);
            assertThat(sansHorodatage(a.getContenu())).doesNotContain("risque", "facteur", "ECARTS_IMMOBILIERS");
        });
    }

    @Test void a_result_received_before_scoring_existed_has_no_risk_and_its_case_is_listed_last() throws Exception {
        long ancien = recevoirDepot(61, "CRC_RABAT");
        deposer(resultat(61, "CRC_RABAT", TERRAIN));
        mvc.perform(get("/dossiers/" + ancien + "/rapprochement").with(rabat()))
            .andExpect(jsonPath("$.effectue").value(true))
            .andExpect(jsonPath("$.risque").doesNotExist());
        assertThat(libellesHistorique(ancien)).last()
            .isEqualTo("Rapprochement avec les administrations (DGI, ANCFCC, NARSA) : 1 écart à examiner");
    }

    @Test void cases_are_sorted_by_risk_score_and_those_without_a_score_come_last() throws Exception {
        long faible = recevoirDepot(62, "CRC_RABAT");
        long eleve = recevoirDepot(63, "CRC_RABAT");
        long enAttente = recevoirDepot(64, "CRC_RABAT");          // rapprochement pas encore reçu
        long sansScore = recevoirDepot(65, "CRC_RABAT");          // reçu avant S34
        long moyen = recevoirDepot(66, "CRC_RABAT");
        long autreRessort = recevoirDepot(67, "CRC_FES");
        deposer(resultatNote(62, 12, "FAIBLE", ""));
        deposer(resultatNote(63, 91, "ELEVE", facteur("ECARTS_REVENUS", "1.0", 100), TERRAIN));
        deposer(resultat(65, "CRC_RABAT"));
        deposer(resultatNote(66, 47, "MOYEN", facteur("ECARTS_PAR_NOM", "1.0", 100), VOITURE));
        deposer(resultat(67, "CRC_FES").replaceFirst("}\\s*$",
            ",\"risque\":{\"score\":99,\"niveau\":\"ELEVE\",\"modele\":\"dop-risque-1\",\"facteurs\":[]}}"));

        mvc.perform(get("/dossiers").param("tri", "risque").with(rabat()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.total").value(5))
            .andExpect(jsonPath("$.dossiers[*].id").value(contains((int) eleve, (int) moyen, (int) faible,
                (int) sansScore, (int) enAttente)))
            .andExpect(jsonPath("$.dossiers[*].niveauRisque").value(contains("ELEVE", "MOYEN", "FAIBLE", null, null)))
            .andExpect(jsonPath("$.dossiers[0].scoreRisque").value(91))
            .andExpect(jsonPath("$.dossiers[3].scoreRisque").value(nullValue()))
            .andExpect(jsonPath("$.dossiers[3].ecartsAExaminer").value(0))
            .andExpect(jsonPath("$.dossiers[4].ecartsAExaminer").value(nullValue()));

        // pagination dans le même ordre ; par défaut, le plus récent d'abord
        mvc.perform(get("/dossiers").param("tri", "risque").param("taille", "2").param("page", "1").with(rabat()))
            .andExpect(jsonPath("$.dossiers[*].id").value(contains((int) faible, (int) sansScore)));
        mvc.perform(get("/dossiers").with(rabat()))
            .andExpect(jsonPath("$.dossiers[*].id").value(contains((int) moyen, (int) sansScore, (int) enAttente,
                (int) eleve, (int) faible)));

        // avec un filtre de statut
        mvc.perform(post("/dossiers/" + faible + "/examen").with(rabat())).andExpect(status().isOk());
        mvc.perform(post("/dossiers/" + moyen + "/examen").with(rabat())).andExpect(status().isOk());
        mvc.perform(get("/dossiers").param("tri", "risque").param("statut", "EN_EXAMEN").with(rabat()))
            .andExpect(jsonPath("$.total").value(2))
            .andExpect(jsonPath("$.dossiers[*].id").value(contains((int) moyen, (int) faible)));

        // ABAC : le dossier d'un autre ressort n'apparaît jamais, même au score le plus haut
        mvc.perform(get("/dossiers").param("tri", "risque").with(magistrat("CRC_FES")))
            .andExpect(jsonPath("$.dossiers[*].id").value(contains((int) autreRessort)));

        mvc.perform(get("/dossiers").param("tri", "score").with(rabat()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champ").value("tri"));
    }

    @Test void invalid_risk_scores_are_refused() throws Exception {
        String valide = facteur("ECARTS_IMMOBILIERS", "1.0", 100);
        for (String invalide : List.of(
                resultatNote(68, 101, "ELEVE", valide),
                resultatNote(68, -1, "FAIBLE", valide),
                resultatNote(68, 82, "CRITIQUE", valide),
                resultatNote(68, 82, "ELEVE", facteur("AGE_DE_L_AGENT", "52", 100)),
                resultatNote(68, 82, "ELEVE", facteur("ECARTS_IMMOBILIERS", "1.0", 120)),
                resultatNote(68, 82, "ELEVE", facteur("ECARTS_IMMOBILIERS", "2000000", 100)),
                resultatNote(68, 82, "ELEVE", valide).replace("dop-risque-1", "modèle <script>"),
                resultatNote(68, 82, "ELEVE", valide).replace("\"score\":82,", "")))
            mvc.perform(post("/interne/rapprochements").with(reconciliation()).contentType(JSON).content(invalide))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/interne/rapprochements").with(reconciliation()).contentType(JSON)
                .content(resultatNote(68, 82, "ELEVE", valide + "," + facteur("ECARTS_IMMOBILIERS", "2.0", 0))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.champ").value("risque"));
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
