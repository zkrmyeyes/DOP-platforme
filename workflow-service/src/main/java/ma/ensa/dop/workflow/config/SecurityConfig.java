package ma.ensa.dop.workflow.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Resource server : vérifie le JWT émis par auth-service (HS256, émetteur, expiration).
 * - claim "role" -> autorité ROLE_xxx ; claim "ressort" (magistrats) -> autorité RESSORT_xxx ;
 * - le jeton intermédiaire MFA (claim "purpose", mot de passe seul) est refusé : il ne donne accès à rien.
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
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(conversionDesDroits())));
        return http.build();
    }

    @Bean
    JwtDecoder jwtDecoder(@Value("${dop.jwt.secret}") String secret,
                          @Value("${dop.jwt.issuer}") String issuer) {
        byte[] octets = secret.getBytes(StandardCharsets.UTF_8);
        if (octets.length < 32)
            throw new IllegalStateException("JWT_SECRET manquant ou trop court (32 octets min)");
        NimbusJwtDecoder decodeur = NimbusJwtDecoder
            .withSecretKey(new SecretKeySpec(octets, "HmacSHA256"))
            .macAlgorithm(MacAlgorithm.HS256)
            .build();
        decodeur.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(issuer),                 // expiration + émetteur
            new JwtClaimValidator<Object>("purpose", Objects::isNull)));   // jeton MFA intermédiaire refusé
        return decodeur;
    }

    static JwtAuthenticationConverter conversionDesDroits() {
        JwtAuthenticationConverter conversion = new JwtAuthenticationConverter();
        conversion.setJwtGrantedAuthoritiesConverter(jwt -> droits(jwt));
        return conversion;
    }

    private static List<GrantedAuthority> droits(Jwt jwt) {
        List<GrantedAuthority> droits = new ArrayList<>();
        String role = jwt.getClaimAsString("role");
        if (role != null) droits.add(new SimpleGrantedAuthority("ROLE_" + role));
        String ressort = jwt.getClaimAsString("ressort");
        if (ressort != null) droits.add(new SimpleGrantedAuthority("RESSORT_" + ressort));
        return droits;
    }
}
