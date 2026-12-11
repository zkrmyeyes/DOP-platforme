package ma.ensa.dop.apigateway.config;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Locale;

/**
 * S31 - Les points d'entrée internes des services (/interne/**, appels entre services avec un compte de service) ne
 * sont jamais joignables depuis l'extérieur : toute requête dont un segment du chemin est « interne » répond 404 sans
 * atteindre le service, quelle que soit la route (ex. /workflow/interne/... avec StripPrefix). Le segment est comparé
 * décodé, sans paramètres de chemin et sans tenir compte de la casse (/workflow/%69nterne, /workflow/INTERNE;x=1).
 */
@Component
public class CheminsInternesFilter implements GlobalFilter, Ordered {
    static final String SEGMENT_INTERNE = "interne";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        if (estInterne(exchange.getRequest().getPath().pathWithinApplication())) {
            exchange.getResponse().setStatusCode(HttpStatus.NOT_FOUND);
            return exchange.getResponse().setComplete();
        }
        return chain.filter(exchange);
    }

    static boolean estInterne(PathContainer chemin) {
        return chemin.elements().stream()
            .filter(PathContainer.PathSegment.class::isInstance)
            .map(e -> ((PathContainer.PathSegment) e).valueToMatch().trim().toLowerCase(Locale.ROOT))
            .anyMatch(SEGMENT_INTERNE::equals);
    }

    /** Avant tout autre filtre (même la limite de débit) : rien n'est fait pour une requête refusée. */
    @Override
    public int getOrder() { return Ordered.HIGHEST_PRECEDENCE; }
}
