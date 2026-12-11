package ma.ensa.dop.reconciliation.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.support.BasicAuthenticationInterceptor;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;

/**
 * S31 - Client HTTP des appels internes : compte de service en HTTP Basic sur chaque requête, délais de connexion et
 * de lecture bornés (spring.http.client.*) pour qu'un service bloqué ne retienne pas le traitement d'un dépôt.
 */
@Configuration
public class ClientInterneConfig {
    @Bean
    RestClient clientInterne(RestClient.Builder builder, ProprietesRapprochement proprietes) {
        return builder
            .requestInterceptor(new BasicAuthenticationInterceptor(proprietes.compte(), proprietes.password(),
                StandardCharsets.UTF_8))
            .build();
    }
}
