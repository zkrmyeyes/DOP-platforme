package ma.ensa.dop.workflow.config;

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
 * Resource server : vérifie le JWT émis par auth-service avec la configuration commune JetonsDop (dop-commons) :
 * HS256, émetteur, expiration ; claim "role" -> ROLE_xxx ; claim "ressort" (magistrats) -> RESSORT_xxx ;
 * le jeton intermédiaire MFA (claim "purpose", mot de passe seul) est refusé : il ne donne accès à rien.
 */
@Configuration
@EnableMethodSecurity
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
