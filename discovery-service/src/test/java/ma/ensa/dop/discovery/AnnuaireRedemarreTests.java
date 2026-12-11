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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * S61 - Un annuaire qui vient de (re)démarrer est vide : pendant 15 s, il refuse les lectures (403) mais accepte les
 * inscriptions. La gateway garde ainsi le dernier registre lu pendant que les services se réinscrivent, au lieu de
 * lire un annuaire vide et de répondre 503 sur toutes ses routes.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "eureka.server.wait-time-in-ms-when-sync-empty=15000")   // valeur de application.yml
class AnnuaireRedemarreTests {
    @Autowired TestRestTemplate client;
    @Value("${EUREKA_PASSWORD}") String motDePasse;

    @Test void a_freshly_started_registry_refuses_reads_but_accepts_registrations() {
        HttpHeaders entetes = new HttpHeaders();
        entetes.setBasicAuth("eureka", motDePasse);
        entetes.setAccept(List.of(MediaType.APPLICATION_JSON));
        assertThat(client.exchange("/eureka/apps", HttpMethod.GET, new HttpEntity<>(entetes), String.class).getStatusCode())
            .isEqualTo(HttpStatus.FORBIDDEN);

        entetes.setContentType(MediaType.APPLICATION_JSON);
        String instance = """
            {"instance":{"instanceId":"essai-service:9999","hostName":"essai-service","app":"ESSAI-SERVICE",
             "ipAddr":"127.0.0.1","vipAddress":"essai-service","status":"UP","port":{"$":9999,"@enabled":"true"},
             "dataCenterInfo":{"@class":"com.netflix.appinfo.InstanceInfo$DefaultDataCenterInfo","name":"MyOwn"}}}""";
        assertThat(client.exchange("/eureka/apps/ESSAI-SERVICE", HttpMethod.POST, new HttpEntity<>(instance, entetes),
            String.class).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }
}
