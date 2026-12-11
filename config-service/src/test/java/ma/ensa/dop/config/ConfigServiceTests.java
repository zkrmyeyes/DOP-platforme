package ma.ensa.dop.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * S61 - Le serveur sert config-repo/ à chaque service (fichier commun et fichier du service, celui-ci prioritaire),
 * seulement avec son mot de passe, et tel quel : les ${VARIABLES} ne sont jamais résolues par le serveur, qui ne
 * divulgue donc aucune valeur de son propre environnement.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ConfigServiceTests {
    /** Les services Java de docker-compose.yml qui lisent leur configuration ici. */
    static final List<String> SERVICES = List.of("api-gateway", "auth-service", "assujettis-service", "declaration-service",
        "document-service", "workflow-service", "reconciliation-service", "notification-service", "audit-service",
        "reporting-service");

    @Autowired TestRestTemplate client;
    @Value("${CONFIG_SERVER_PASSWORD}") String motDePasse;
    private final ObjectMapper json = new ObjectMapper();

    private ResponseEntity<String> lire(String chemin) {
        return client.withBasicAuth("config", motDePasse).getForEntity(chemin, String.class);
    }

    /** Valeur servie pour une clé, dans la première source (la plus prioritaire) qui la définit. */
    private static String valeur(JsonNode configuration, String cle) {
        for (JsonNode source : configuration.get("propertySources")) {
            JsonNode v = source.get("source").get(cle);
            if (v != null) return v.asText();
        }
        return null;
    }

    @Test void without_the_password_nothing_is_served_but_health_stays_open() {
        assertThat(client.getForEntity("/auth-service/default", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(client.withBasicAuth("config", "mauvais-mot-de-passe").getForEntity("/auth-service/default", String.class)
            .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        ResponseEntity<String> sante = client.getForEntity("/actuator/health", String.class);
        assertThat(sante.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(sante.getBody()).contains("\"UP\"");
    }

    @Test void each_service_gets_its_own_file_before_the_common_one() throws Exception {
        JsonNode declaration = json.readTree(lire("/declaration-service/default").getBody());
        List<String> sources = new ArrayList<>();
        declaration.get("propertySources").forEach(s -> sources.add(s.get("name").asText()));
        assertThat(sources).hasSize(2);
        assertThat(sources.get(0)).endsWith("config-repo/declaration-service.yml");
        assertThat(sources.get(1)).endsWith("config-repo/application.yml");

        assertThat(valeur(declaration, "spring.datasource.url")).isEqualTo("jdbc:postgresql://postgres:5432/declaration");
        assertThat(valeur(declaration, "spring.datasource.username")).isEqualTo("declaration");
        assertThat(valeur(declaration, "dop.services.assujettis-url")).isEqualTo("http://assujettis-service:8082");
        assertThat(valeur(declaration, "eureka.client.enabled")).isEqualTo("true");
        assertThat(valeur(declaration, "eureka.client.fetch-registry")).isEqualTo("false");

        // La gateway : routes vers les services de l'annuaire, et elle seule lit l'annuaire.
        JsonNode gateway = json.readTree(lire("/api-gateway/default").getBody());
        assertThat(valeur(gateway, "spring.cloud.gateway.server.webflux.routes[0].uri")).isEqualTo("lb://auth-service");
        assertThat(valeur(gateway, "eureka.client.fetch-registry")).isEqualTo("true");
    }

    @Test void placeholders_are_served_unresolved_and_no_value_of_the_server_environment_leaks() {
        for (String service : SERVICES) {
            ResponseEntity<String> reponse = lire("/" + service + "/default");
            assertThat(reponse.getStatusCode()).as(service).isEqualTo(HttpStatus.OK);
            // EUREKA_PASSWORD et DB_PASSWORD existent dans l'environnement du serveur (application.properties de test) :
            // leur valeur ne sort jamais, seuls les noms des variables sont servis.
            assertThat(reponse.getBody()).as(service)
                .doesNotContain("valeur-connue-du-serveur-seulement")
                .contains("http://eureka:${EUREKA_PASSWORD}@discovery-service:8761/eureka/")
                .contains("\"eureka.instance.hostname\":\"${spring.application.name}\"");
        }
    }
}
