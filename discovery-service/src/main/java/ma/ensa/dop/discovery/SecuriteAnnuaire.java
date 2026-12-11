package ma.ensa.dop.discovery;

import org.springframework.boot.actuate.autoconfigure.security.servlet.EndpointRequest;
import org.springframework.boot.actuate.health.HealthEndpoint;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * S61 - Seuls les services qui connaissent le mot de passe de l'annuaire (EUREKA_PASSWORD, fichier .env) peuvent s'y
 * inscrire ou le lire : un conteneur compromis ne peut ni détourner une route en inscrivant une fausse instance, ni
 * cartographier la plateforme sans lui. Le tableau de bord est protégé de la même façon. Seule la santé reste ouverte,
 * pour le healthcheck de Docker.
 */
@Configuration
public class SecuriteAnnuaire {

    /**
     * Point sensible revu (Sonar java:S4502, protection CSRF levée pour {@code /eureka/**} seulement) : configuration
     * prescrite par Spring Cloud Netflix pour sécuriser un annuaire. Ces requêtes viennent de clients Eureka, sans
     * navigateur ni cookie de session (HTTP Basic, sans état) ; l'annuaire n'est joignable que sur le réseau isolé des
     * services (S57). Le tableau de bord, seule page destinée à un navigateur, garde la protection CSRF.
     */
    @Bean
    @SuppressWarnings("java:S4502")
    SecurityFilterChain filtresAnnuaire(HttpSecurity http) throws Exception {
        return http
            .authorizeHttpRequests(acces -> acces
                .requestMatchers(EndpointRequest.to(HealthEndpoint.class)).permitAll()
                .anyRequest().authenticated())
            .httpBasic(Customizer.withDefaults())
            // API de machine à machine : les clients Eureka inscrivent, renouvellent et retirent leurs instances
            // (POST, PUT, DELETE) sans jeton CSRF, en s'authentifiant à chaque requête (HTTP Basic, sans session).
            .csrf(csrf -> csrf.ignoringRequestMatchers("/eureka/**"))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .build();
    }
}
