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
import reactor.netty.http.client.PrematureCloseException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * S58 - Un service arrêté ne fait pas tomber la gateway : ses routes répondent 503 (ou 502 si la connexion est
 * coupée pendant la requête), rapidement et sans trace d'erreur, pendant que les autres routes continuent de répondre.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ServiceIndisponibleTests {
    private static HttpServer enMarche;     // service qui répond
    private static ServerSocket coupure;    // service qui ferme la connexion sans répondre

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry registre) throws IOException {
        int portFerme;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) { portFerme = s.getLocalPort(); }
        enMarche = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        enMarche.createContext("/", echange -> {
            byte[] corps = "ok".getBytes(StandardCharsets.UTF_8);
            echange.sendResponseHeaders(200, corps.length);
            echange.getResponseBody().write(corps);
            echange.close();
        });
        enMarche.start();
        coupure = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread fermeture = new Thread(ServiceIndisponibleTests::fermerChaqueConnexion);
        fermeture.setDaemon(true);
        fermeture.start();

        route(registre, 0, "arrete", "http://127.0.0.1:" + portFerme);                 // connexion refusée
        route(registre, 1, "inconnu", "http://service-arrete.invalid:8085");          // nom absent du DNS
        route(registre, 2, "coupe", "http://127.0.0.1:" + coupure.getLocalPort());
        route(registre, 3, "en-marche", "http://127.0.0.1:" + enMarche.getAddress().getPort());
    }

    private static void route(DynamicPropertyRegistry registre, int i, String id, String uri) {
        String prefixe = "spring.cloud.gateway.server.webflux.routes[" + i + "]";
        registre.add(prefixe + ".id", () -> id);
        registre.add(prefixe + ".uri", () -> uri);
        registre.add(prefixe + ".predicates[0]", () -> "Path=/" + id + "/**");
    }

    private static void fermerChaqueConnexion() {
        while (!coupure.isClosed()) {
            try (Socket s = coupure.accept()) {
                s.getInputStream().read(new byte[4096]);     // lit la requête puis ferme sans répondre
            } catch (IOException e) {
                if (!coupure.isClosed()) throw new UncheckedIOException(e);
            }
        }
    }

    @AfterAll
    static void arreter() throws IOException {
        enMarche.stop(0);
        coupure.close();
    }

    @Autowired WebTestClient client;

    @Test void a_stopped_service_gets_a_503_with_retry_after_instead_of_a_500() {
        for (String route : new String[] {"arrete", "inconnu"}) {
            client.get().uri("/" + route + "/dossiers").exchange()
                .expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
                .expectHeader().valueEquals(HttpHeaders.RETRY_AFTER, "10")
                .expectBody()
                .jsonPath("$.status").isEqualTo(503)
                .jsonPath("$.error").isEqualTo("Service Unavailable")
                .jsonPath("$.service").isEqualTo(route)
                .jsonPath("$.message").isEqualTo("Service momentanément indisponible. Réessayez dans quelques instants.");
        }
    }

    @Test void a_connection_dropped_before_the_response_gets_a_502() {
        client.get().uri("/coupe/dossiers").exchange()
            .expectStatus().isEqualTo(HttpStatus.BAD_GATEWAY)
            .expectBody().jsonPath("$.service").isEqualTo("coupe");
    }

    @Test void the_other_routes_keep_answering_and_other_errors_keep_the_default_handling() {
        client.get().uri("/arrete/dossiers").exchange().expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        client.get().uri("/en-marche/dossiers").exchange()
            .expectStatus().isOk()
            .expectBody(String.class).isEqualTo("ok");
        // Route inconnue : réponse 404 habituelle de Spring Boot, pas un 503.
        client.get().uri("/route-inexistante").exchange()
            .expectStatus().isNotFound()
            .expectBody().jsonPath("$.status").isEqualTo(404).jsonPath("$.path").isEqualTo("/route-inexistante");
    }

    @Test void only_errors_of_an_unreachable_service_are_mapped() {
        assertThat(ServiceIndisponibleHandler.statut(new ConnectException("Connection refused")))
            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(ServiceIndisponibleHandler.statut(new IllegalStateException("enveloppe", new UnknownHostException("x"))))
            .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(ServiceIndisponibleHandler.statut(PrematureCloseException.TEST_EXCEPTION))
            .isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(ServiceIndisponibleHandler.statut(new IllegalStateException("autre erreur"))).isNull();
        assertThat(ServiceIndisponibleHandler.statut(new IOException("autre erreur"))).isNull();
    }
}
