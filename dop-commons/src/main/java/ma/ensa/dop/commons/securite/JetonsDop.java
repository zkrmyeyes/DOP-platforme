package ma.ensa.dop.commons.securite;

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

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Configuration JWT commune aux services "resource server" : ils vérifient le jeton émis par auth-service
 * (même secret HS256, émetteur, expiration) et traduisent ses claims en autorités Spring :
 * "role" -> ROLE_xxx, "ressort" (magistrats) -> RESSORT_xxx.
 * Le jeton intermédiaire de la double authentification (claim "purpose", émis après le mot de passe seul,
 * avant le code TOTP) est refusé : il ne donne accès à aucun service.
 */
public final class JetonsDop {
    public static final String CLAIM_ROLE = "role";
    public static final String CLAIM_RESSORT = "ressort";
    public static final String CLAIM_USAGE = "purpose";
    private static final int OCTETS_MIN = 32;

    private JetonsDop() { }

    /** Décodeur HS256 : signature, expiration, émetteur ; jeton intermédiaire MFA refusé. */
    public static JwtDecoder decodeur(String secret, String emetteur) {
        byte[] octets = secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
        if (octets.length < OCTETS_MIN)
            throw new IllegalStateException("JWT_SECRET manquant ou trop court (32 octets min)");
        NimbusJwtDecoder decodeur = NimbusJwtDecoder
            .withSecretKey(new SecretKeySpec(octets, "HmacSHA256"))
            .macAlgorithm(MacAlgorithm.HS256)
            .build();
        decodeur.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(emetteur),                  // expiration + émetteur
            new JwtClaimValidator<Object>(CLAIM_USAGE, Objects::isNull)));    // jeton MFA intermédiaire refusé
        return decodeur;
    }

    /** Claims du jeton -> autorités Spring (rôle, et ressort des magistrats). */
    public static JwtAuthenticationConverter conversionDesDroits() {
        JwtAuthenticationConverter conversion = new JwtAuthenticationConverter();
        conversion.setJwtGrantedAuthoritiesConverter(JetonsDop::droits);
        return conversion;
    }

    static List<GrantedAuthority> droits(Jwt jwt) {
        List<GrantedAuthority> droits = new ArrayList<>();
        String role = jwt.getClaimAsString(CLAIM_ROLE);
        if (role != null) droits.add(new SimpleGrantedAuthority("ROLE_" + role));
        String ressort = jwt.getClaimAsString(CLAIM_RESSORT);
        if (ressort != null) droits.add(new SimpleGrantedAuthority("RESSORT_" + ressort));
        return droits;
    }
}
