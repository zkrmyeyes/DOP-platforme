package ma.ensa.dop.apigateway.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * S61 - Les routes de docker compose, lues dans config-repo/api-gateway.yml (configuration centralisée) : chaque
 * chemin public mène au service désigné par son nom dans l'annuaire (lb://), avec le bon chemin (StripPrefix ou non).
 * L'annuaire est remplacé ici par une liste fixe d'instances (spring.cloud.discovery.client.simple) ; un service sans
 * instance inscrite répond 503 avec Retry-After, comme un service injoignable (S58).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.config.import=file:../config-repo/api-gateway.yml",
    "eureka.client.enabled=false",
})
class RoutesCentraliseesTests {
    /** Chemin public (gateway) -> service attendu et chemin reçu par le service. */
    private static final Map<String, String[]> ROUTES = Map.of(
        "/auth/login", new String[] {"auth-service", "/auth/login"},
        "/assujettis/me/verification", new String[] {"assujettis-service", "/assujettis/me/verification"},
        "/declarations/12", new String[] {"declaration-service", "/declarations/12"},
        "/document/actuator/health", new String[] {"document-service", "/actuator/health"},
        "/workflow/dossiers", new String[] {"workflow-service", "/dossiers"},
        "/reconciliation/ecarts", new String[] {"reconciliation-service", "/ecarts"},
        "/notification/mes-notifications", new String[] {"notification-service", "/mes-notifications"},
        "/audit/events", new String[] {"audit-service", "/audit/events"},
        "/reporting/statistiques", new String[] {"reporting-service", "/statistiques"});
    private static final List<HttpServer> SERVICES = new ArrayList<>();

    @DynamicPropertySource
    static void annuaire(DynamicPropertyRegistry registre) throws IOException {
        for (String[] attendu : ROUTES.values()) {
            String nom = attendu[0];
            HttpServer service = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            service.createContext("/", echange -> {
                byte[] corps = (nom + " " + echange.getRequestURI().getPath()).getBytes(StandardCharsets.UTF_8);
                echange.sendResponseHeaders(200, corps.length);
                echange.getResponseBody().write(corps);
                echange.close();
            });
            service.start();
            SERVICES.add(service);
            registre.add("spring.cloud.discovery.client.simple.instances." + nom + "[0].uri",
                () -> "http://127.0.0.1:" + service.getAddress().getPort());
        }
        // scoring-service : aucune instance inscrite. Redis absent (port fermé) : le rate limiting laisse passer (S58).
        int portFerme;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) { portFerme = s.getLocalPort(); }
        registre.add("spring.data.redis.host", () -> "127.0.0.1");
        registre.add("spring.data.redis.port", () -> portFerme);
    }

    @AfterAll
    static void arreter() {
        SERVICES.forEach(s -> s.stop(0));
    }

    @Autowired WebTestClient client;
    @org.springframework.boot.test.web.server.LocalServerPort int port;

    @Test void each_public_path_reaches_its_service_found_in_the_registry() {
        ROUTES.forEach((chemin, attendu) -> client.get().uri(chemin).exchange()
            .expectStatus().isOk()
            .expectBody(String.class).isEqualTo(attendu[0] + " " + attendu[1]));
    }

    @Test void internal_endpoints_of_the_services_are_never_reachable_through_the_gateway() {
        for (String chemin : List.of("/workflow/interne/rapprochements", "/workflow/INTERNE/rapprochements",
                "/workflow/%69nterne/rapprochements", "/workflow/interne;x=1/rapprochements",
                "/declarations/interne/declarations/12/rapprochement", "/notification/interne", "/interne/assujettis/identite"))
            client.post().uri(java.net.URI.create("http://localhost:" + port + chemin)).exchange()
                .expectStatus().isNotFound()
                .expectBody(String.class).value(corps -> org.assertj.core.api.Assertions.assertThat(
                    java.util.Objects.toString(corps, "")).as("aucun service atteint : " + chemin).doesNotContain("-service"));
        // un mot qui contient « interne » n'est pas un segment interne
        client.get().uri("/workflow/internes").exchange()
            .expectStatus().isOk()
            .expectBody(String.class).isEqualTo("workflow-service /internes");
    }

    @Test void a_service_absent_from_the_registry_answers_503_with_retry_after() {
        client.get().uri("/scoring/health").exchange()
            .expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
            .expectHeader().valueEquals(HttpHeaders.RETRY_AFTER, "10")
            .expectBody()
            .jsonPath("$.status").isEqualTo(503)
            .jsonPath("$.service").isEqualTo("scoring")
            .jsonPath("$.message").isEqualTo("Service momentanément indisponible. Réessayez dans quelques instants.");
    }
}
