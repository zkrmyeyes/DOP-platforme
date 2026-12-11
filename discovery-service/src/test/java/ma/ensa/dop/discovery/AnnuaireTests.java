package ma.ensa.dop.discovery;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * S61 - L'annuaire accepte l'inscription, le renouvellement et le retrait d'une instance par l'API REST d'Eureka (celle
 * qu'utilisent les clients Java et scoring-service), mais seulement avec son mot de passe ; sa santé reste ouverte.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AnnuaireTests {
    private static final String INSTANCE = """
        {"instance":{"instanceId":"essai-service:9999","hostName":"essai-service","app":"ESSAI-SERVICE",
         "ipAddr":"127.0.0.1","vipAddress":"essai-service","secureVipAddress":"essai-service","status":"UP",
         "port":{"$":9999,"@enabled":"true"},"securePort":{"$":443,"@enabled":"false"},
         "healthCheckUrl":"http://essai-service:9999/health","statusPageUrl":"http://essai-service:9999/health",
         "homePageUrl":"http://essai-service:9999/",
         "dataCenterInfo":{"@class":"com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo","name":"MyOwn"},
         "leaseInfo":{"renewalIntervalInSecs":10,"durationInSecs":30}}}""";

    @Autowired TestRestTemplate client;
    @Value("${EUREKA_PASSWORD}") String motDePasse;

    private ResponseEntity<String> appel(HttpMethod methode, String chemin, String corps, String utilisateur, String mdp) {
        HttpHeaders entetes = new HttpHeaders();
        entetes.setAccept(List.of(MediaType.APPLICATION_JSON));
        if (corps != null) entetes.setContentType(MediaType.APPLICATION_JSON);
        if (utilisateur != null) entetes.setBasicAuth(utilisateur, mdp);
        return client.exchange(chemin, methode, new HttpEntity<>(corps, entetes), String.class);
    }

    private ResponseEntity<String> appel(HttpMethod methode, String chemin, String corps) {
        return appel(methode, chemin, corps, "eureka", motDePasse);
    }

    @Test void without_the_password_the_registry_and_its_dashboard_are_refused() {
        assertThat(appel(HttpMethod.GET, "/eureka/apps", null, null, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(appel(HttpMethod.POST, "/eureka/apps/ESSAI-SERVICE", INSTANCE, null, null).getStatusCode())
            .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(appel(HttpMethod.GET, "/eureka/apps", null, "eureka", "mauvais-mot-de-passe").getStatusCode())
            .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(appel(HttpMethod.GET, "/", null, null, null).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(appel(HttpMethod.GET, "/", null, "eureka", motDePasse).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test void health_stays_open_for_the_docker_healthcheck() {
        ResponseEntity<String> sante = appel(HttpMethod.GET, "/actuator/health", null, null, null);
        assertThat(sante.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(sante.getBody()).contains("\"UP\"");
    }

    @Test void an_instance_registers_renews_its_lease_and_deregisters() throws InterruptedException {
        assertThat(appel(HttpMethod.POST, "/eureka/apps/ESSAI-SERVICE", INSTANCE).getStatusCode())
            .isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<String> lue = appel(HttpMethod.GET, "/eureka/apps/ESSAI-SERVICE", null);
        assertThat(lue.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(lue.getBody()).contains("\"instanceId\":\"essai-service:9999\"", "\"hostName\":\"essai-service\"",
            "\"status\":\"UP\"");

        assertThat(appel(HttpMethod.PUT, "/eureka/apps/ESSAI-SERVICE/essai-service:9999", null).getStatusCode())
            .isEqualTo(HttpStatus.OK);
        // Bail inconnu (instance jamais inscrite, ou retirée) : 404, le client se réinscrit alors.
        assertThat(appel(HttpMethod.PUT, "/eureka/apps/ESSAI-SERVICE/inconnue:1", null).getStatusCode())
            .isEqualTo(HttpStatus.NOT_FOUND);

        assertThat(appel(HttpMethod.DELETE, "/eureka/apps/ESSAI-SERVICE/essai-service:9999", null).getStatusCode())
            .isEqualTo(HttpStatus.OK);
        // Les lectures passent par un cache rafraîchi toutes les 3 s (response-cache-update-interval-ms).
        HttpStatus apresRetrait = HttpStatus.OK;
        for (int i = 0; i < 40 && apresRetrait == HttpStatus.OK; i++) {
            Thread.sleep(250);
            apresRetrait = HttpStatus.valueOf(appel(HttpMethod.GET, "/eureka/apps/ESSAI-SERVICE", null).getStatusCode().value());
        }
        assertThat(apresRetrait).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
