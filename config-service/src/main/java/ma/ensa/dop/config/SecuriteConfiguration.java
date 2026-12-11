package ma.ensa.dop.config;

import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * S61 - La configuration (adresses des bases, routes de la gateway, réglages de sécurité) n'est servie qu'aux
 * services qui connaissent CONFIG_SERVER_PASSWORD (fichier .env). Seule la santé reste ouverte, pour Docker.
 * Lecture seule : aucun service n'envoie de requête autre que GET, la protection CSRF reste donc active.
 */
@Configuration
public class SecuriteConfiguration {

    @Bean
    SecurityFilterChain filtresConfiguration(HttpSecurity http) throws Exception {
        return http
            .authorizeHttpRequests(acces -> acces
                .requestMatchers(EndpointRequest.to(HealthEndpoint.class)).permitAll()
                .anyRequest().authenticated())
            .httpBasic(Customizer.withDefaults())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .build();
    }
}
