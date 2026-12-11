package ma.ensa.dop.commons.securite;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * S31 - Comptes des services autorisés à appeler les points d'entrée internes (/interne/**) de ce service :
 * <pre>
 * dop.interne.actif=true
 * dop.interne.comptes.reconciliation-service.password=${RECONCILIATION_SERVICE_PASSWORD}
 * </pre>
 * Un compte par service appelant, déclaré seulement chez les services qu'il appelle (moindre privilège). Le mot de
 * passe vient de l'environnement (fichier .env, jamais versionné) ; il n'est gardé en mémoire que haché (BCrypt).
 */
@ConfigurationProperties(prefix = "dop.interne")
public record ComptesInternes(boolean actif, Map<String, Compte> comptes) {
    /** Longueurs admises : assez long pour ne pas se deviner, et dans la limite de BCrypt (72 octets). */
    static final int LONGUEUR_MIN = 16;
    static final int OCTETS_MAX = 72;
    private static final Pattern NOM = Pattern.compile("[a-z][a-z0-9-]{1,62}");

    public ComptesInternes {
        comptes = comptes == null ? Map.of() : Map.copyOf(comptes);
    }

    /** Un compte de service : son mot de passe, lu dans l'environnement. */
    public record Compte(String password) {
        @Override
        public String toString() { return "Compte[password=***]"; }
    }

    /** Comptes vérifiés puis hachés ; refuse de démarrer sur une configuration incomplète ou faible. */
    InMemoryUserDetailsManager utilisateurs() {
        if (comptes.isEmpty())
            throw new IllegalStateException("dop.interne.actif=true sans aucun compte (dop.interne.comptes.<service>.password)");
        PasswordEncoder hachage = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        List<UserDetails> utilisateurs = new ArrayList<>();
        comptes.forEach((nom, compte) -> {
            if (!NOM.matcher(nom).matches())
                throw new IllegalStateException("Compte de service invalide : « " + nom + " » (nom du service attendu)");
            String mdp = compte == null ? null : compte.password();
            if (mdp == null || mdp.isBlank() || mdp.length() < LONGUEUR_MIN)
                throw new IllegalStateException("Mot de passe du compte de service " + nom + " absent ou trop court ("
                    + LONGUEUR_MIN + " caractères au moins, voir .env.example)");
            if (mdp.getBytes(StandardCharsets.UTF_8).length > OCTETS_MAX)
                throw new IllegalStateException("Mot de passe du compte de service " + nom + " trop long (" + OCTETS_MAX
                    + " octets au plus)");
            utilisateurs.add(User.withUsername(nom).password(hachage.encode(mdp)).roles(AppelsInternesAutoConfiguration.ROLE).build());
        });
        return new InMemoryUserDetailsManager(utilisateurs);
    }
}
