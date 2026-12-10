package ma.ensa.dop.document.client;

import com.sun.net.httpserver.HttpServer;
import ma.ensa.dop.document.exception.ServiceIndisponibleException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Appels réels (serveur HTTP local) : relais du jeton et de l'IP, 404/403 -> vide, autre erreur -> 503. */
class DeclarationsHttpClientTest {
    private HttpServer serveur;
    private final Map<String, String> entetes = new ConcurrentHashMap<>();
    private DeclarationsHttpClient client;

    private void repondre(String chemin, int statut, String corps) {
        serveur.createContext(chemin, echange -> {
            entetes.put("authorization", String.valueOf(echange.getRequestHeaders().getFirst("Authorization")));
            entetes.put("ip", String.valueOf(echange.getRequestHeaders().getFirst("X-Real-IP")));
            byte[] octets = corps.getBytes(StandardCharsets.UTF_8);
            echange.getResponseHeaders().set("Content-Type", "application/json");
            echange.sendResponseHeaders(statut, octets.length == 0 ? -1 : octets.length);
            if (octets.length > 0) echange.getResponseBody().write(octets);
            echange.close();
        });
    }

    @BeforeEach void demarrer() throws IOException {
        serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serveur.start();
        client = new DeclarationsHttpClient(RestClient.builder(), "http://127.0.0.1:" + serveur.getAddress().getPort());
    }

    @AfterEach void arreter() { serveur.stop(0); }

    @Test void the_magistrate_token_and_ip_are_relayed_and_only_the_declarant_is_read() {
        repondre("/declarations/examen/7", 200,
            "{\"declaration\":{\"id\":7},\"declarantEmail\":\"sara@test.ma\",\"biensImmobiliers\":[{\"id\":1}]}");
        assertThat(client.declarantEnExamen(7, "jeton-magistrat", "10.0.0.9")).contains("sara@test.ma");
        assertThat(entetes).containsEntry("authorization", "Bearer jeton-magistrat").containsEntry("ip", "10.0.0.9");
    }

    @Test void another_jurisdiction_or_a_draft_reads_as_empty() {
        repondre("/declarations/examen/8", 404, "{\"error\":\"Déclaration introuvable\"}");
        repondre("/declarations/examen/9", 403, "");
        assertThat(client.declarantEnExamen(8, "j", null)).isEmpty();
        assertThat(client.declarantEnExamen(9, "j", null)).isEmpty();
    }

    @Test void the_owner_view_is_read_the_same_way() {
        repondre("/declarations/42", 200, "{\"id\":42,\"type\":\"INITIALE\",\"statut\":\"BROUILLON\",\"anneeReference\":2026}");
        assertThat(client.trouver(42, "jeton", null)).get().extracting(DeclarationResume::estBrouillon).isEqualTo(true);
    }

    @Test void other_errors_mean_the_service_is_unavailable() {
        repondre("/declarations/examen/10", 400, "{}");
        assertThatThrownBy(() -> client.declarantEnExamen(10, "j", null)).isInstanceOf(ServiceIndisponibleException.class);
        serveur.stop(0);
        assertThatThrownBy(() -> client.declarantEnExamen(11, "j", null)).isInstanceOf(ServiceIndisponibleException.class);
    }
}
