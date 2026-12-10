package ma.ensa.dop.apigateway.config;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * S67 - Transmet aux services l'IP réelle du client dans X-Real-IP (journal des accès). La valeur envoyée
 * par le client est toujours remplacée par celle que calcule la gateway : elle ne peut pas être imposée.
 * (Les en-têtes X-Forwarded-* sont retirés par la gateway, faute de "trusted-proxies" configurés.)
 */
public class ClientIpFilter implements GlobalFilter, Ordered {
    private final IpClient ips;

    public ClientIpFilter(IpClient ips) { this.ips = ips; }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String ip = ips.resoudre(exchange.getRequest());
        ServerHttpRequest requete = exchange.getRequest().mutate().headers(h -> h.set(IpClient.ENTETE, ip)).build();
        return chain.filter(exchange.mutate().request(requete).build());
    }

    @Override
    public int getOrder() { return Ordered.HIGHEST_PRECEDENCE; }
}
