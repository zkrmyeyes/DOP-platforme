package ma.ensa.dop.commons.securite;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * S31 - Points d'entrée internes (/interne/**) : appels d'un service à un autre sur le réseau isolé dop-net, sans
 * utilisateur derrière (ex. reconciliation-service lit une déclaration déposée pour la recouper).
 * <ul>
 *   <li>Chaîne de sécurité propre, avant celle du JWT : HTTP Basic avec un compte de service (rôle SERVICE), voir
 *       {@link ComptesInternes}. Un jeton d'utilisateur n'y ouvre rien (401), et un compte de service n'ouvre aucun
 *       autre point d'entrée (la chaîne JWT ne lit pas HTTP Basic).</li>
 *   <li>Ces chemins ne sont pas routés par la gateway : ils ne sont joignables que depuis dop-net.</li>
 *   <li>Chaque contrôleur interne porte aussi {@code @PreAuthorize("hasRole('SERVICE')")} (matrice des accès, S54),
 *       et ses accès sont journalisés comme les autres (S67, chemin /interne/** dans dop.journal.chemins).</li>
 * </ul>
 * Active seulement avec {@code dop.interne.actif=true} (docker compose, via config-repo).
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "dop.interne", name = "actif", havingValue = "true")
@EnableConfigurationProperties(ComptesInternes.class)
public class AppelsInternesAutoConfiguration {
    public static final String CHEMINS = "/interne/**";
    public static final String ROLE = "SERVICE";

    /**
     * CSRF désactivé sur /interne/** seulement (règle java:S4502) : ces points d'entrée ne servent aucun navigateur,
     * n'émettent ni ne lisent de cookie de session (STATELESS) et exigent les identifiants du compte de service à
     * chaque requête. Une requête forgée depuis un navigateur ne peut donc pas s'y authentifier.
     */
    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 10)
    @SuppressWarnings("java:S4502")
    SecurityFilterChain appelsInternes(HttpSecurity http, ComptesInternes comptes) throws Exception {
        http.securityMatcher(CHEMINS)
            .authorizeHttpRequests(a -> a.anyRequest().hasRole(ROLE))
            .httpBasic(Customizer.withDefaults())
            .userDetailsService(comptes.utilisateurs())
            .csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .requestCache(cache -> cache.disable());
        return http.build();
    }
}
