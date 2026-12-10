package ma.ensa.dop.apigateway.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

/**
 * Cle de rate limiting : l'adresse IP du client. Chaque IP dispose de son propre seuil
 * (voir config-repo/api-gateway.yml, S61 : redis-rate-limiter.replenishRate / burstCapacity).
 * S67 : derriere le frontend (nginx), c'est l'IP du navigateur qui compte, pas celle de nginx.
 */
@Configuration
public class RateLimiterConfig {
    private final IpClient ips;

    public RateLimiterConfig() { this(IpClient.PROXIES_PAR_DEFAUT); }

    @Autowired
    public RateLimiterConfig(@Value("${dop.gateway.proxies-de-confiance:" + IpClient.PROXIES_PAR_DEFAUT + "}") String proxies) {
        this.ips = new IpClient(proxies);
    }

    @Bean
    KeyResolver ipKeyResolver() {
        return exchange -> Mono.just(ips.resoudre(exchange.getRequest()));
    }

    @Bean
    ClientIpFilter clientIpFilter() {
        return new ClientIpFilter(ips);
    }
}
