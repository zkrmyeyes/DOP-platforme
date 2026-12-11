package ma.ensa.dop.reconciliation;

import ma.ensa.dop.reconciliation.amqp.ConsommateurDepots;
import ma.ensa.dop.reconciliation.client.RefusDefinitifException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.rabbit.support.ListenerExecutionFailedException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.amqp.RabbitRetryTemplateCustomizer;
import org.springframework.boot.test.autoconfigure.web.client.AutoConfigureMockRestServiceServer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpServerErrorException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServiceUnavailable;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * S31 - Rapprochement d'un dépôt de bout en bout, les services appelés étant simulés : identité de l'agent
 * (assujettis-service), contenu de la déclaration (declaration-service), comparaison avec les connecteurs simulés
 * DGI, ANCFCC et NARSA, score de risque (scoring-service, S34), résultat déposé chez workflow-service ; avec le compte
 * de service sur chaque appel.
 */
@SpringBootTest
@AutoConfigureMockRestServiceServer
class RapprochementFlowTests {
    private static final String BASIC = "Basic " + Base64.getEncoder().encodeToString(
        "reconciliation-service:mot-de-passe-de-test-rapprochement".getBytes(StandardCharsets.UTF_8));
    private static final String IDENTITE = "http://localhost:8082/interne/assujettis/identite";
    private static final String RESULTAT = "http://localhost:8085/interne/rapprochements";
    private static final String SCORE = "http://localhost:8090/interne/score";
    private static final String RISQUE_MOYEN = """
        {"score":47,"niveau":"MOYEN","modele":"dop-risque-1",
         "facteurs":[{"code":"ECARTS_IMMOBILIERS","valeur":1.0,"part":100}]}""";

    @Autowired ConsommateurDepots consommateur;
    @Autowired MockRestServiceServer services;
    @Autowired RabbitRetryTemplateCustomizer refusDefinitifSansNouvelEssai;

    @BeforeEach void reinitialiser() { services.reset(); }

    private static Message depot(long declarationId, String email) {
        String json = """
            {"declarationId":%d,"numeroDepot":"DOP-2026-%06d","declarantEmail":"%s","type":"INITIALE",
             "anneeReference":2026,"soumiseLe":"2026-12-10T09:59:58Z","categorieAssujetti":"FONCTIONNAIRE_ETAT",
             "ressort":"CRC_RABAT"}""".formatted(declarationId, declarationId, email);
        return MessageBuilder.withBody(json.getBytes(StandardCharsets.UTF_8)).setMessageId("evt-" + declarationId).build();
    }

    private static String contenu(long declarationId, String immobiliers, String mobiliers, String revenus) {
        return """
            {"declarationId":%d,"numeroDepot":"DOP-2026-%06d","declarantEmail":"x@dop-demo.test","ressort":"CRC_RABAT",
             "type":"INITIALE","anneeReference":2026,"soumiseLe":"2026-12-10T09:59:58Z",
             "biensImmobiliers":[%s],"biensMobiliers":[%s],"anneeRevenus":2025,"revenus":[%s],"horsDelai":false}"""
            .formatted(declarationId, declarationId, immobiliers, mobiliers, revenus);
    }

    /** S34 - Appel du score de risque : les seuls indicateurs (rien d'autre), avec le compte de service. */
    private void score(String indicateurs, String reponse) {
        services.expect(requestTo(SCORE))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header(HttpHeaders.AUTHORIZATION, BASIC))
            .andExpect(content().json(indicateurs, JsonCompareMode.STRICT))
            .andRespond(withSuccess(reponse, MediaType.APPLICATION_JSON));
    }

    private static String indicateurs(int immobiliers, int vehicules, int revenus, int parNom, String rapport,
                                      String progression, boolean horsDelai) {
        return """
            {"ecartsImmobiliers":%d,"ecartsVehicules":%d,"ecartsRevenus":%d,"ecartsParNom":%d,
             "patrimoineSurRevenus":%s,"progressionPatrimoine":%s,"depotHorsDelai":%s}"""
            .formatted(immobiliers, vehicules, revenus, parNom, rapport, progression, horsDelai);
    }

    private void identite(String email, String cin, String nom, String prenom) {
        services.expect(requestTo(IDENTITE))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header(HttpHeaders.AUTHORIZATION, BASIC))
            .andExpect(content().json("{\"email\":\"" + email + "\"}"))
            .andRespond(withSuccess("{\"cin\":\"%s\",\"nom\":\"%s\",\"prenom\":\"%s\"}".formatted(cin, nom, prenom),
                MediaType.APPLICATION_JSON));
    }

    private void declaration(long id, String json) {
        services.expect(requestTo("http://localhost:8083/interne/declarations/" + id + "/rapprochement"))
            .andExpect(method(HttpMethod.GET))
            .andExpect(header(HttpHeaders.AUTHORIZATION, BASIC))
            .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
    }

    @Test void a_deposit_is_compared_with_the_three_administrations_and_the_discrepancies_go_to_workflow() {
        identite("imane.tazi@dop-demo.test", "ZZ90002", "Tazi", "Imane");
        declaration(43, contenu(43,
            "{\"adresse\":\"Appartement, avenue Fal Ould Oumeir, Agdal, Rabat\",\"superficie\":96,\"valeur\":1100000,\"modeAcquisition\":\"ACHAT\"}",
            "",
            "{\"categorie\":\"TRAITEMENT_SALAIRE\",\"montantAnnuel\":238000}"));
        score(indicateurs(1, 0, 0, 0, "4.62", "0", false), RISQUE_MOYEN);   // 1 100 000 / 238 000
        services.expect(requestTo(RESULTAT))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header(HttpHeaders.AUTHORIZATION, BASIC))
            .andExpect(jsonPath("$.declarationId").value(43))
            .andExpect(jsonPath("$.numeroDepot").value("DOP-2026-000043"))
            .andExpect(jsonPath("$.ressort").value("CRC_RABAT"))
            .andExpect(jsonPath("$.sources").value(contains("DGI", "ANCFCC", "NARSA")))
            .andExpect(jsonPath("$.ecarts.length()").value(1))
            .andExpect(jsonPath("$.ecarts[0].source").value("ANCFCC"))
            .andExpect(jsonPath("$.ecarts[0].type").value("BIEN_IMMOBILIER_NON_DECLARE"))
            .andExpect(jsonPath("$.ecarts[0].correspondance").value("CIN"))
            .andExpect(jsonPath("$.ecarts[0].reference").value("Titre foncier 48213/07"))
            .andExpect(jsonPath("$.ecarts[0].detail").value(containsString("Terrain de 450 m² à Témara")))
            .andExpect(jsonPath("$.risque.score").value(47))
            .andExpect(jsonPath("$.risque.niveau").value("MOYEN"))
            .andExpect(jsonPath("$.risque.modele").value("dop-risque-1"))
            .andExpect(jsonPath("$.risque.facteurs[0].code").value("ECARTS_IMMOBILIERS"))
            .andExpect(jsonPath("$.risque.facteurs[0].part").value(100))
            .andRespond(withStatus(HttpStatus.CREATED));

        consommateur.recevoir(depot(43, "Imane.Tazi@dop-demo.test"));

        services.verify();
    }

    @Test void a_declaration_matching_every_administration_sends_a_result_without_discrepancy() {
        identite("nadia.alaoui@dop-demo.test", "ZZ90001", "Alaoui", "Nadia");
        declaration(44, contenu(44,
            "{\"adresse\":\"Appartement, Hay Riad, Rabat\",\"superficie\":118,\"valeur\":1300000,\"modeAcquisition\":\"ACHAT\"}",
            "{\"categorie\":\"VEHICULE\",\"designation\":\"Dacia Logan (2020)\",\"valeurEstimee\":90000}",
            "{\"categorie\":\"TRAITEMENT_SALAIRE\",\"montantAnnuel\":176000}"));
        score(indicateurs(0, 0, 0, 0, "7.90", "0", false),             // (1 300 000 + 90 000) / 176 000
            "{\"score\":5,\"niveau\":\"FAIBLE\",\"modele\":\"dop-risque-1\",\"facteurs\":[]}");
        services.expect(requestTo(RESULTAT))
            .andExpect(jsonPath("$.ecarts.length()").value(0))
            .andExpect(jsonPath("$.risque.score").value(5))
            .andExpect(jsonPath("$.risque.facteurs.length()").value(0))
            .andRespond(withStatus(HttpStatus.CREATED));

        consommateur.recevoir(depot(44, "nadia.alaoui@dop-demo.test"));

        services.verify();
    }

    @Test void an_old_record_without_cin_found_by_name_is_sent_as_a_possible_homonym() {
        identite("soufiane.errami@dop-demo.test", "ZZ90005", "Errami", "Soufiane");
        declaration(45, contenu(45, "", "", "{\"categorie\":\"TRAITEMENT_SALAIRE\",\"montantAnnuel\":200000}"));
        score(indicateurs(0, 0, 0, 1, "0", "0", false), RISQUE_MOYEN);     // rattaché par le nom : compté à part
        services.expect(requestTo(RESULTAT))
            .andExpect(jsonPath("$.ecarts.length()").value(1))
            .andExpect(jsonPath("$.ecarts[0].correspondance").value("NOM"))
            .andExpect(jsonPath("$.ecarts[0].reference").value("Titre foncier 5120/12"))
            .andRespond(withStatus(HttpStatus.CREATED));

        consommateur.recevoir(depot(45, "soufiane.errami@dop-demo.test"));

        services.verify();
    }

    @Test void the_witness_with_several_discrepancies_gets_them_all() {
        identite("hicham.lahlou@dop-demo.test", "ZZ90006", "Lahlou", "Hicham");
        declaration(46, contenu(46,
            "{\"adresse\":\"Appartement, Souissi, Rabat\",\"superficie\":110,\"valeur\":1500000,\"modeAcquisition\":\"ACHAT\"}",
            "", "{\"categorie\":\"TRAITEMENT_SALAIRE\",\"montantAnnuel\":260000}"));
        score(indicateurs(1, 1, 1, 0, "5.77", "0", false), RISQUE_MOYEN);
        services.expect(requestTo(RESULTAT))
            .andExpect(jsonPath("$.ecarts[*].type").value(contains("REVENUS_SOUS_DECLARES", "BIEN_IMMOBILIER_NON_DECLARE",
                "VEHICULE_NON_DECLARE")))
            .andRespond(withStatus(HttpStatus.CREATED));

        consommateur.recevoir(depot(46, "hicham.lahlou@dop-demo.test"));

        services.verify();
    }

    @Test void an_unknown_agent_or_declaration_goes_to_the_dead_letter_queue() {
        services.expect(requestTo(IDENTITE)).andRespond(withResourceNotFound());
        assertThatThrownBy(() -> consommateur.recevoir(depot(47, "inconnu@dop-demo.test")))
            .isInstanceOf(RefusDefinitifException.class)
            .hasMessageNotContaining("inconnu@");
        services.verify();

        services.reset();
        identite("imane.tazi@dop-demo.test", "ZZ90002", "Tazi", "Imane");
        services.expect(requestTo("http://localhost:8083/interne/declarations/48/rapprochement"))
            .andRespond(withResourceNotFound());
        assertThatThrownBy(() -> consommateur.recevoir(depot(48, "imane.tazi@dop-demo.test")))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        services.verify();
    }

    @Test void an_unavailable_service_leaves_the_deposit_to_be_retried() {
        identite("imane.tazi@dop-demo.test", "ZZ90002", "Tazi", "Imane");
        declaration(49, contenu(49, "", "", ""));
        score(indicateurs(2, 0, 1, 0, "0", "0", false), RISQUE_MOYEN);     // déclaration vide : 2 titres, revenus
        services.expect(requestTo(RESULTAT)).andRespond(withServiceUnavailable());

        assertThatThrownBy(() -> consommateur.recevoir(depot(49, "imane.tazi@dop-demo.test")))
            .isInstanceOf(HttpServerErrorException.class)
            .isNotInstanceOf(AmqpRejectAndDontRequeueException.class);
        services.verify();
    }

    @Test void a_renewal_is_scored_on_the_growth_of_assets_since_the_previous_declaration() {
        identite("nadia.alaoui@dop-demo.test", "ZZ90001", "Alaoui", "Nadia");
        declaration(52, """
            {"declarationId":52,"numeroDepot":"DOP-2026-000052","declarantEmail":"x@dop-demo.test","ressort":"CRC_RABAT",
             "type":"RENOUVELLEMENT","anneeReference":2026,"soumiseLe":"2026-12-10T09:59:58Z",
             "biensImmobiliers":[{"adresse":"Appartement, Hay Riad, Rabat","superficie":118,"valeur":1300000},
                                 {"adresse":"Villa, Harhoura, Témara","superficie":400,"valeur":2500000}],
             "biensMobiliers":[{"categorie":"VEHICULE","designation":"Dacia Logan (2020)","valeurEstimee":90000}],
             "anneeRevenus":2025,"revenus":[{"categorie":"TRAITEMENT_SALAIRE","montantAnnuel":176000}],"horsDelai":true,
             "precedente":{"type":"INITIALE","anneeReference":2024,"soumiseLe":"2024-03-01T10:00:00Z",
                           "patrimoine":1390000,"revenus":170000}}""");
        // patrimoine : 3 890 000, soit 22,10 années de revenus ; hausse de 2 500 000 en 2 ans pour 176 000 par an
        score(indicateurs(0, 0, 0, 0, "22.10", "7.10", true), """
            {"score":91,"niveau":"ELEVE","modele":"dop-risque-1","facteurs":[
             {"code":"PROGRESSION_PATRIMOINE","valeur":7.1,"part":80},
             {"code":"PATRIMOINE_SUR_REVENUS","valeur":22.1,"part":15},
             {"code":"DEPOT_HORS_DELAI","valeur":1.0,"part":5}]}""");
        services.expect(requestTo(RESULTAT))
            .andExpect(jsonPath("$.risque.score").value(91))
            .andExpect(jsonPath("$.risque.niveau").value("ELEVE"))
            .andExpect(jsonPath("$.risque.facteurs[*].code").value(contains("PROGRESSION_PATRIMOINE",
                "PATRIMOINE_SUR_REVENUS", "DEPOT_HORS_DELAI")))
            .andRespond(withStatus(HttpStatus.CREATED));

        consommateur.recevoir(depot(52, "nadia.alaoui@dop-demo.test"));

        services.verify();
    }

    @Test void without_a_score_no_result_is_sent_the_deposit_is_retried_or_refused() {
        // scoring-service arrêté : le dépôt sera retenté
        identite("imane.tazi@dop-demo.test", "ZZ90002", "Tazi", "Imane");
        declaration(53, contenu(53, "", "", ""));
        services.expect(requestTo(SCORE)).andRespond(withServiceUnavailable());
        assertThatThrownBy(() -> consommateur.recevoir(depot(53, "imane.tazi@dop-demo.test")))
            .isInstanceOf(HttpServerErrorException.class)
            .isNotInstanceOf(AmqpRejectAndDontRequeueException.class);
        services.verify();

        // indicateurs refusés (422) ou réponse hors des bornes : refus définitif (file de lettres mortes)
        for (var reponse : List.of(withStatus(HttpStatus.UNPROCESSABLE_ENTITY),
                withSuccess("{\"score\":140,\"niveau\":\"ELEVE\"}", MediaType.APPLICATION_JSON),
                withSuccess("{\"score\":40}", MediaType.APPLICATION_JSON))) {
            services.reset();
            identite("imane.tazi@dop-demo.test", "ZZ90002", "Tazi", "Imane");
            declaration(53, contenu(53, "", "", ""));
            services.expect(requestTo(SCORE)).andRespond(reponse);
            assertThatThrownBy(() -> consommateur.recevoir(depot(53, "imane.tazi@dop-demo.test")))
                .isInstanceOf(RefusDefinitifException.class);
            services.verify();
        }
    }

    @Test void an_invalid_announcement_is_refused_without_calling_anyone() {
        String valide = new String(depot(50, "a@dop-demo.test").getBody(), StandardCharsets.UTF_8);
        for (String invalide : new String[] {"pas du JSON", "null", valide.replace("a@dop-demo.test", "pas-une-adresse"),
                valide.replace("DOP-2026-000050", "X"), valide.replace("CRC_RABAT", "rabat")})
            assertThatThrownBy(() -> consommateur.recevoir(MessageBuilder.withBody(invalide.getBytes(StandardCharsets.UTF_8))
                .build())).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        services.verify();
    }

    @Test void a_definitive_refusal_is_not_retried_but_an_unavailable_service_is() {
        RetryTemplate essais = new RetryTemplate();
        refusDefinitifSansNouvelEssai.customize(RabbitRetryTemplateCustomizer.Target.LISTENER, essais);
        Message m = depot(51, "a@dop-demo.test");

        AtomicInteger refus = new AtomicInteger();
        assertThatThrownBy(() -> essais.execute(c -> {
            refus.incrementAndGet();
            throw new ListenerExecutionFailedException("échec", new RefusDefinitifException("introuvable"), m);
        })).isInstanceOf(ListenerExecutionFailedException.class);
        assertThat(refus).hasValue(1);

        AtomicInteger indisponible = new AtomicInteger();
        assertThatThrownBy(() -> essais.execute(c -> {
            indisponible.incrementAndGet();
            throw new ListenerExecutionFailedException("échec",
                HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "", HttpHeaders.EMPTY, null, null), m);
        })).isInstanceOf(ListenerExecutionFailedException.class);
        assertThat(indisponible).hasValue(6);
    }
}
