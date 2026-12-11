package ma.ensa.dop.commons.journal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/**
 * S67 / S39 - Journalise CHAQUE accès aux chemins métier du service : consultation (GET), création (POST),
 * modification (PUT/PATCH), suppression (DELETE), dépôt (POST .../soumission), y compris les accès refusés.
 * Placé après la chaîne Spring Security : l'utilisateur authentifié est connu. Seuls la méthode, le chemin
 * (identifiants techniques), le code de réponse, le rôle et l'IP sont envoyés : aucun contenu métier.
 */
public class JournalAccesFilter extends OncePerRequestFilter {
    /**
     * Attribut de requête qu'un contrôleur peut poser pour compléter l'entrée de journal (identifiants techniques
     * ou valeurs non personnelles uniquement), ex. : "DELAI_REPONSE_OBSERVATION : 60 -> 45 jours" (S73).
     */
    public static final String ATTRIBUT_DETAILS = JournalAccesFilter.class.getName() + ".details";
    private static final Logger log = LoggerFactory.getLogger(JournalAccesFilter.class);
    private static final AntPathMatcher COMPARATEUR = new AntPathMatcher();

    private final PublicateurEvenements publicateur;
    private final ResolveurIpClient ips;
    private final String service;
    private final List<String> chemins;

    public JournalAccesFilter(PublicateurEvenements publicateur, ResolveurIpClient ips, String service, List<String> chemins) {
        this.publicateur = publicateur;
        this.ips = ips;
        this.service = service;
        this.chemins = List.copyOf(chemins);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest requete) {
        String chemin = chemin(requete);
        return chemins.stream().noneMatch(motif -> COMPARATEUR.match(motif, chemin));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain suite)
        throws ServletException, IOException {
        Integer statutErreur = null;
        try {
            suite.doFilter(requete, reponse);
        } catch (ServletException | IOException | RuntimeException e) {
            statutErreur = statutDe(e);
            throw e;
        } finally {
            journaliser(requete, statutErreur != null ? statutErreur : reponse.getStatus());
        }
    }

    private void journaliser(HttpServletRequest requete, int statut) {
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            String acteur = auth != null && auth.isAuthenticated() ? auth.getName() : "anonyme";
            String role = auth == null ? null : auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_")).map(a -> a.substring(5))
                .findFirst().orElse(null);
            Object motif = requete.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            Object complement = requete.getAttribute(ATTRIBUT_DETAILS);
            String chemin = chemin(requete);
            MessageAudit entree = new MessageAudit(service, acteur, role, action(requete.getMethod(), chemin), chemin,
                Integer.toString(statut), ips.resoudre(requete), Instant.now(),
                requete.getMethod() + " " + (motif != null ? motif : chemin) + (complement != null ? " : " + complement : ""));
            publicateur.publier(TopologieAmqp.cleAudit(service), entree);
        } catch (RuntimeException e) {
            // Le journal ne doit jamais casser la réponse déjà produite ; l'échec est signalé.
            log.error("Entrée de journal non enregistrée pour {} {} : {}", requete.getMethod(), chemin(requete), e.getMessage());
        }
    }

    static String action(String methode, String chemin) {
        return switch (methode) {
            case "GET", "HEAD" -> "CONSULTATION";
            case "POST" -> {
                if (chemin.endsWith("/soumission")) yield "SOUMISSION";
                if (chemin.endsWith("/validation")) yield "VALIDATION";     // S70 : validation d'une liste
                if (chemin.endsWith("/import")) yield "IMPORT";             // S11 : import d'un fichier
                if (chemin.endsWith("/examen")) yield "EXAMEN";             // S26 : examen d'un dossier de suivi
                if (chemin.endsWith("/cloture")) yield "CLOTURE";           // S30 : clôture d'un dossier
                if (chemin.endsWith("/observations")) yield "OBSERVATION";  // S27 : observation d'un magistrat
                if (chemin.endsWith("/reponse")) yield "REPONSE";           // S28 : réponse du déclarant
                if (chemin.endsWith("/transmission-parquet")) yield "TRANSMISSION_PARQUET"; // S72
                if (chemin.endsWith("/decision")) yield "DECISION_ECART";   // S33 : écart faux positif ou confirmé
                if (chemin.endsWith("/identite")) yield "CONSULTATION";     // S31 : identité d'un agent (appel interne)
                if (chemin.endsWith("/rapprochements")) yield "RAPPROCHEMENT"; // S31 : résultat d'un rapprochement
                if (chemin.endsWith("/mot-de-passe/oubli")) yield "MOT_DE_PASSE_OUBLIE";              // S68
                if (chemin.endsWith("/mot-de-passe/reinitialisation")) yield "REINITIALISATION_MOT_DE_PASSE"; // S68
                if (chemin.endsWith("/mot-de-passe/initial")) yield "CHANGEMENT_MOT_DE_PASSE";        // S48
                yield "CREATION";
            }
            case "PUT", "PATCH" -> {
                if (chemin.contains("/parametres-legaux/")) yield "PARAMETRE_LEGAL";                   // S73
                if (chemin.endsWith("/statut")) yield "STATUT_COMPTE";                                // S48/S68
                if (chemin.endsWith("/role")) yield "ROLE_COMPTE";                                    // S48
                if (chemin.endsWith("/ressort")) yield "RESSORT_COMPTE";                              // S48
                if (chemin.endsWith("/mot-de-passe")) yield "REINITIALISATION_MOT_DE_PASSE";          // S68
                yield "MODIFICATION";
            }
            case "DELETE" -> chemin.endsWith("/mfa") ? "REINITIALISATION_MFA" : "SUPPRESSION";       // S64
            default -> methode;
        };
    }

    /** Code HTTP final d'une exception qui remonte (traduite plus haut par Spring Security ou le conteneur). */
    static int statutDe(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof AccessDeniedException) return 403;
            if (t instanceof AuthenticationException) return 401;
        }
        return 500;
    }

    private static String chemin(HttpServletRequest requete) {
        String uri = requete.getRequestURI();
        String contexte = requete.getContextPath();
        return contexte != null && !contexte.isEmpty() && uri.startsWith(contexte) ? uri.substring(contexte.length()) : uri;
    }
}
