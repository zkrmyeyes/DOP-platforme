package ma.ensa.dop.auth.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Réponse de connexion : jeton d'accès ; ou défi MFA (mfaRequired + jeton intermédiaire à échanger avec le code) ;
 * ou, pour un magistrat ou un administrateur sans MFA (S64), activation obligatoire (mfaSetupRequired + jeton
 * d'enrôlement), sans jeton d'accès ; ou, pour un compte créé par un administrateur (S48), changement du mot de passe
 * provisoire (passwordChangeRequired + jeton intermédiaire dans mfaToken).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LoginResponse(String accessToken, String tokenType, Long expiresIn,
                            Boolean mfaRequired, String mfaToken, Boolean mfaSetupRequired,
                            Boolean passwordChangeRequired) {
    public static LoginResponse token(String t, long ttl) { return new LoginResponse(t, "Bearer", ttl, null, null, null, null); }
    public static LoginResponse mfaChallenge(String t, long ttl) { return new LoginResponse(null, null, ttl, true, t, null, null); }
    public static LoginResponse mfaSetupRequired(String t, long ttl) {
        return new LoginResponse(null, null, ttl, null, t, true, null);
    }
    /** S48 - Compte créé par un administrateur : choisir son mot de passe (jeton intermédiaire dans mfaToken). */
    public static LoginResponse passwordChangeRequired(String t, long ttl) {
        return new LoginResponse(null, null, ttl, null, t, null, true);
    }
}
