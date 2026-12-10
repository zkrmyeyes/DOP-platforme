package ma.ensa.dop.commons.securite;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JetonsDopTest {
    private static final String SECRET = "test-only-secret-0123456789-abcdefghij";
    private static final String EMETTEUR = "dop-auth-service";
    private final JwtDecoder decodeur = JetonsDop.decodeur(SECRET, EMETTEUR);

    private static String jeton(String secret, String emetteur, Instant expiration, Map<String, Object> claims) throws Exception {
        JWTClaimsSet.Builder contenu = new JWTClaimsSet.Builder().subject("sara@test.ma").issuer(emetteur)
            .issueTime(new Date()).expirationTime(Date.from(expiration));
        claims.forEach(contenu::claim);
        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), contenu.build());
        jwt.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
        return jwt.serialize();
    }

    private static Instant dansCinqMinutes() { return Instant.now().plusSeconds(300); }

    @Test void a_token_from_auth_service_is_accepted_and_its_role_and_jurisdiction_become_authorities() throws Exception {
        Jwt jwt = decodeur.decode(jeton(SECRET, EMETTEUR, dansCinqMinutes(), Map.of("role", "MAGISTRAT", "ressort", "CRC_RABAT")));

        assertThat(jwt.getSubject()).isEqualTo("sara@test.ma");
        assertThat(JetonsDop.droits(jwt)).extracting(GrantedAuthority::getAuthority)
            .containsExactly("ROLE_MAGISTRAT", "RESSORT_CRC_RABAT");
        assertThat(JetonsDop.conversionDesDroits().convert(jwt).getAuthorities()).hasSize(2);
    }

    @Test void the_intermediate_mfa_token_is_refused() throws Exception {
        String mfa = jeton(SECRET, EMETTEUR, dansCinqMinutes(), Map.of("purpose", "mfa"));
        assertThatThrownBy(() -> decodeur.decode(mfa)).isInstanceOf(JwtException.class);
    }

    @Test void forged_expired_or_foreign_tokens_are_refused() throws Exception {
        String autreSecret = jeton("un-autre-secret-de-32-octets-au-moins!!", EMETTEUR, dansCinqMinutes(), Map.of("role", "ADMIN"));
        String expire = jeton(SECRET, EMETTEUR, Instant.now().minusSeconds(600), Map.of("role", "ADMIN"));
        String etranger = jeton(SECRET, "un-autre-emetteur", dansCinqMinutes(), Map.of("role", "ADMIN"));

        assertThatThrownBy(() -> decodeur.decode(autreSecret)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decodeur.decode(expire)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decodeur.decode(etranger)).isInstanceOf(JwtException.class);
    }

    @Test void a_missing_or_short_secret_stops_the_service() {
        assertThatThrownBy(() -> JetonsDop.decodeur("trop-court", EMETTEUR)).isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("JWT_SECRET");
        assertThatThrownBy(() -> JetonsDop.decodeur(null, EMETTEUR)).isInstanceOf(IllegalStateException.class);
    }

    @Test void a_token_without_role_grants_no_authority() throws Exception {
        Jwt jwt = decodeur.decode(jeton(SECRET, EMETTEUR, dansCinqMinutes(), Map.of()));
        assertThat(JetonsDop.droits(jwt)).isEmpty();
    }
}
