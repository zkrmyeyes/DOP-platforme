package ma.ensa.dop.apigateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** S67 - IP du client transmise aux services dans X-Real-IP. */
class ClientIpFilterTest {
    private final RateLimiterConfig config = new RateLimiterConfig();

    private static MockServerWebExchange requete(String pair, String entete) {
        MockServerHttpRequest.BaseBuilder<?> r = MockServerHttpRequest.get("/declarations")
            .remoteAddress(new InetSocketAddress(pair, 40000));
        if (entete != null) r.header(IpClient.ENTETE, entete);
        return MockServerWebExchange.from(r.build());
    }

    private static String transmise(ClientIpFilter filtre, MockServerWebExchange exchange) {
        AtomicReference<String> vue = new AtomicReference<>();
        GatewayFilterChain suite = (ServerWebExchange e) -> {
            vue.set(e.getRequest().getHeaders().getFirst(IpClient.ENTETE));
            return Mono.empty();
        };
        filtre.filter(exchange, suite).block();
        return vue.get();
    }

    @Test
    void derriere_le_frontend_l_ip_du_navigateur_est_transmise() {
        assertEquals("203.0.113.7", transmise(config.clientIpFilter(), requete("172.18.0.11", "203.0.113.7")));
    }

    @Test
    void un_client_externe_ne_peut_pas_imposer_son_ip() {
        assertEquals("203.0.113.50", transmise(config.clientIpFilter(), requete("203.0.113.50", "1.2.3.4")));
    }

    @Test
    void sans_en_tete_l_adresse_de_connexion_est_transmise() {
        assertEquals("203.0.113.50", transmise(config.clientIpFilter(), requete("203.0.113.50", null)));
    }

    @Test
    void le_rate_limiting_compte_par_navigateur_derriere_le_frontend() {
        assertEquals("203.0.113.7", config.ipKeyResolver().resolve(requete("172.18.0.11", "203.0.113.7")).block());
        assertEquals("198.51.100.2", config.ipKeyResolver().resolve(requete("172.18.0.11", "198.51.100.2")).block());
    }
}
