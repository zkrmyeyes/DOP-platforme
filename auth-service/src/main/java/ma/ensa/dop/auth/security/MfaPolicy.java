package ma.ensa.dop.auth.security;

import ma.ensa.dop.auth.Role;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * S64 (NF-02) - Rôles pour lesquels la double authentification est obligatoire : sans MFA actif, la connexion
 * ne délivre aucun jeton d'accès mais seulement un jeton d'enrôlement, et le MFA ne peut pas être désactivé.
 * Pour les autres rôles (le déclarant), il reste facultatif. Liste réglée par {@code dop.mfa.roles-obligatoires}.
 */
@Component
public class MfaPolicy {
    private final Set<Role> obligatoires;

    public MfaPolicy(@Value("${dop.mfa.roles-obligatoires:MAGISTRAT,ADMIN}") String roles) {
        EnumSet<Role> set = EnumSet.noneOf(Role.class);
        Arrays.stream(roles.split(","))
            .map(String::trim)
            .filter(r -> !r.isEmpty())
            .forEach(r -> set.add(role(r)));
        this.obligatoires = Collections.unmodifiableSet(set);
    }

    public boolean obligatoirePour(Role role) {
        return role != null && obligatoires.contains(role);
    }

    public Set<Role> rolesObligatoires() { return obligatoires; }

    private static Role role(String nom) {
        try {
            return Role.valueOf(nom.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            // erreur de configuration : on refuse de démarrer plutôt que d'ignorer un rôle mal orthographié
            throw new IllegalStateException("dop.mfa.roles-obligatoires : rôle inconnu « " + nom + " »", e);
        }
    }
}
