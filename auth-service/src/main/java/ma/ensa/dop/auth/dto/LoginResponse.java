package ma.ensa.dop.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Réponse de connexion : jeton d'accès ; ou défi MFA (mfaRequired + jeton intermédiaire à échanger avec le code) ;
 * ou, pour un magistrat ou un administrateur sans MFA (S64), activation obligatoire (mfaSetupRequired + jeton
 * d'enrôlement), sans jeton d'accès.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LoginResponse(String accessToken, String tokenType, Long expiresIn,
                            Boolean mfaRequired, String mfaToken, Boolean mfaSetupRequired) {
    public static LoginResponse token(String t, long ttl) { return new LoginResponse(t, "Bearer", ttl, null, null, null); }
    public static LoginResponse mfaChallenge(String t, long ttl) { return new LoginResponse(null, null, ttl, true, t, null); }
    public static LoginResponse mfaSetupRequired(String t, long ttl) {
        return new LoginResponse(null, null, ttl, null, t, true);
    }
}
