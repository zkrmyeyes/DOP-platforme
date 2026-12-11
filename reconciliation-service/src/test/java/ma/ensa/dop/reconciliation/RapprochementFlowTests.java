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
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpServerErrorException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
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
 * DGI, ANCFCC et NARSA, résultat déposé chez workflow-service ; avec le compte de service sur chaque appel.
 */
@SpringBootTest
@AutoConfigureMockRestServiceServer
class RapprochementFlowTests {
    private static final String BASIC = "Basic " + Base64.getEncoder().encodeToString(
        "reconciliation-service:mot-de-passe-de-test-rapprochement".getBytes(StandardCharsets.UTF_8));
    private static final String IDENTITE = "http://localhost:8082/interne/assujettis/identite";
    private static final String RESULTAT = "http://localhost:8085/interne/rapprochements";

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
             "biensImmobiliers":[%s],"biensMobiliers":[%s],"anneeRevenus":2025,"revenus":[%s]}"""
            .formatted(declarationId, declarationId, immobiliers, mobiliers, revenus);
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
        services.expect(requestTo(RESULTAT))
            .andExpect(jsonPath("$.ecarts.length()").value(0))
            .andRespond(withStatus(HttpStatus.CREATED));

        consommateur.recevoir(depot(44, "nadia.alaoui@dop-demo.test"));

        services.verify();
    }

    @Test void an_old_record_without_cin_found_by_name_is_sent_as_a_possible_homonym() {
        identite("soufiane.errami@dop-demo.test", "ZZ90005", "Errami", "Soufiane");
        declaration(45, contenu(45, "", "", "{\"categorie\":\"TRAITEMENT_SALAIRE\",\"montantAnnuel\":200000}"));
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
        services.expect(requestTo(RESULTAT)).andRespond(withServiceUnavailable());

        assertThatThrownBy(() -> consommateur.recevoir(depot(49, "imane.tazi@dop-demo.test")))
            .isInstanceOf(HttpServerErrorException.class)
            .isNotInstanceOf(AmqpRejectAndDontRequeueException.class);
        services.verify();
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
