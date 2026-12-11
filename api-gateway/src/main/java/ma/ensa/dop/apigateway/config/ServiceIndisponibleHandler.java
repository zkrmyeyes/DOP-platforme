package ma.ensa.dop.apigateway.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.NotFoundException;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.PrematureCloseException;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;

/**
 * S58 - Un service arrêté ou en cours de redémarrage ne doit pas ressembler à une panne de la gateway.
 * Sans ce gestionnaire, Spring répond 500 (avec une trace d'erreur dans le journal) quand le service d'une route est
 * injoignable. Ici :
 * - service injoignable (connexion refusée, nom inconnu du DNS de Docker, délai de connexion dépassé) ou absent de
 *   l'annuaire (S61 : arrêté proprement, il s'en est retiré ; pas encore réinscrit après un redémarrage) : 503
 *   « Service Unavailable » avec {@code Retry-After}, et un simple avertissement dans le journal ;
 * - connexion coupée avant la réponse (service arrêté pendant la requête) : 502 « Bad Gateway ».
 * Les autres routes ne sont pas concernées et continuent de répondre. Toute autre erreur suit le traitement par
 * défaut de Spring Boot (gestionnaire d'ordre -1), qui reste en place : ce gestionnaire n'est volontairement pas un
 * ErrorWebExceptionHandler, dont la présence désactiverait celui de Spring Boot.
 */
@Component
@Order(-2)
public class ServiceIndisponibleHandler implements WebExceptionHandler {
    /** Délai suggéré au client avant de réessayer : le temps d'un redémarrage par Docker. */
    static final String REESSAYER_APRES_SECONDES = "10";
    private static final Logger log = LoggerFactory.getLogger(ServiceIndisponibleHandler.class);

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        HttpStatus statut = statut(ex);
        ServerHttpResponse reponse = exchange.getResponse();
        if (statut == null || reponse.isCommitted()) return Mono.error(ex);

        String service = service(exchange);
        log.warn("Route {} : {} ({}), réponse {}", service, raison(ex, statut), ex.getClass().getSimpleName(), statut.value());
        reponse.setStatusCode(statut);
        reponse.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        if (statut == HttpStatus.SERVICE_UNAVAILABLE) reponse.getHeaders().set(HttpHeaders.RETRY_AFTER, REESSAYER_APRES_SECONDES);
        String message = statut == HttpStatus.SERVICE_UNAVAILABLE
            ? "Service momentanément indisponible. Réessayez dans quelques instants."
            : "Le service a interrompu la réponse. Réessayez dans quelques instants.";
        byte[] corps = """
            {"status":%d,"error":"%s","service":"%s","message":"%s"}"""
            .formatted(statut.value(), statut.getReasonPhrase(), service, message).getBytes(StandardCharsets.UTF_8);
        return reponse.writeWith(Mono.just(reponse.bufferFactory().wrap(corps)));
    }

    /** Code à renvoyer pour cette erreur, ou null si elle ne relève pas d'un service injoignable. */
    static HttpStatus statut(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            // ConnectException couvre la connexion refusée et le délai de connexion dépassé (ConnectTimeoutException).
            if (t instanceof ConnectException || t instanceof UnknownHostException || t instanceof NoRouteToHostException)
                return HttpStatus.SERVICE_UNAVAILABLE;
            // S61 : route lb:// d'un service qu'aucune instance ne représente dans l'annuaire
            if (t instanceof NotFoundException) return HttpStatus.SERVICE_UNAVAILABLE;
            if (t instanceof PrematureCloseException) return HttpStatus.BAD_GATEWAY;
        }
        return null;
    }

    private static String raison(Throwable ex, HttpStatus statut) {
        if (statut == HttpStatus.BAD_GATEWAY) return "connexion coupée avant la réponse";
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof NotFoundException) return "service absent de l'annuaire";
        }
        return "service injoignable";
    }

    /** Identifiant de la route (nom du service dans la configuration : lettres, chiffres et tirets). */
    private static String service(ServerWebExchange exchange) {
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        return route != null && route.getId().matches("[A-Za-z0-9_-]{1,64}") ? route.getId() : "inconnu";
    }
}
