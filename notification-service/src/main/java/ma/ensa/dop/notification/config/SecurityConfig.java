package ma.ensa.dop.notification.config;

import ma.ensa.dop.commons.securite.JetonsDop;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Resource server : JWT d'auth-service vérifié par la configuration commune JetonsDop (HS256, émetteur, expiration,
 * jeton intermédiaire refusé). Chaque utilisateur connecté ne lit que ses propres notifications (claim "sub").
 */
@Configuration
@EnableMethodSecurity   // S54 : règles @PreAuthorize explicites sur les contrôleurs
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())   // API stateless avec token Bearer : pas de cookie de session, donc pas de CSRF
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/health").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(JetonsDop.conversionDesDroits())));
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(@Value("${dop.jwt.secret}") String secret, @Value("${dop.jwt.issuer}") String issuer) {
        return JetonsDop.decodeur(secret, issuer);
    }
}
