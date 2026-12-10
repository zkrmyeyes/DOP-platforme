package ma.ensa.dop.declaration.config;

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
 * Ce service est un "resource server" : il vérifie le JWT émis par auth-service (configuration commune
 * JetonsDop de dop-commons : HS256, émetteur, expiration) et transforme le claim "role" en autorité Spring
 * (ROLE_xxx). S64 : les jetons intermédiaires (défi MFA, enrôlement MFA forcé), délivrés après le seul mot de
 * passe, sont refusés : sans second facteur, aucun accès.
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
