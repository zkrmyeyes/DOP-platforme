package ma.ensa.dop.commons.journal;

import jakarta.servlet.ServletException;
import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerMapping;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class JournalAccesFilterTest {
    private final PublicateurEvenements publicateur = mock(PublicateurEvenements.class);
    private final JournalAccesFilter filtre = new JournalAccesFilter(publicateur,
        new ResolveurIpClient(ResolveurIpClient.PROXIES_PAR_DEFAUT), "declaration-service", List.of("/declarations/**"));

    @AfterEach void nettoyer() { SecurityContextHolder.clearContext(); }

    private static void connecte(String email, String role) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
            email, null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private MessageAudit entreePubliee() {
        ArgumentCaptor<Object> contenu = ArgumentCaptor.forClass(Object.class);
        verify(publicateur).publier(eq("audit.declaration-service"), contenu.capture());
        return (MessageAudit) contenu.getValue();
    }

    @Test void a_consultation_is_journaled_with_who_what_when_and_origin_ip() throws Exception {
        connecte("sara@test.ma", "DECLARANT");
        MockHttpServletRequest r = new MockHttpServletRequest("GET", "/declarations/42");
        r.setRemoteAddr("172.18.0.5");
        r.addHeader("X-Real-IP", "203.0.113.7");
        r.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/declarations/{id}");

        filtre.doFilter(r, new MockHttpServletResponse(), new MockFilterChain());

        MessageAudit e = entreePubliee();
        assertThat(e.service()).isEqualTo("declaration-service");
        assertThat(e.actor()).isEqualTo("sara@test.ma");
        assertThat(e.actorRole()).isEqualTo("DECLARANT");
        assertThat(e.action()).isEqualTo("CONSULTATION");
        assertThat(e.resource()).isEqualTo("/declarations/42");
        assertThat(e.outcome()).isEqualTo("200");
        assertThat(e.sourceIp()).isEqualTo("203.0.113.7");
        assertThat(e.occurredAt()).isNotNull();
        assertThat(e.details()).isEqualTo("GET /declarations/{id}");
    }

    @Test void a_controller_may_complete_the_entry_with_non_personal_details() throws Exception {
        connecte("admin@test.ma", "ADMIN");
        MockHttpServletRequest r = new MockHttpServletRequest("PUT", "/declarations/parametres-legaux/DELAI_DEPOT_CESSATION");
        r.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/declarations/parametres-legaux/{code}");
        MockFilterChain controleur = new MockFilterChain() {
            @Override public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                req.setAttribute(JournalAccesFilter.ATTRIBUT_DETAILS, "DELAI_DEPOT_CESSATION : 2 -> 3 mois");
            }
        };

        filtre.doFilter(r, new MockHttpServletResponse(), controleur);

        MessageAudit e = entreePubliee();
        assertThat(e.action()).isEqualTo("PARAMETRE_LEGAL");
        assertThat(e.details()).isEqualTo("PUT /declarations/parametres-legaux/{code} : DELAI_DEPOT_CESSATION : 2 -> 3 mois");
    }

    @Test void a_refused_access_is_journaled_as_403() {
        connecte("juge@test.ma", "MAGISTRAT");
        MockHttpServletRequest r = new MockHttpServletRequest("GET", "/declarations");
        MockFilterChain refus = new MockFilterChain() {
            @Override public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res)
                throws ServletException {
                throw new ServletException("Request processing failed", new AccessDeniedException("Access Denied"));
            }
        };
        assertThatThrownBy(() -> filtre.doFilter(r, new MockHttpServletResponse(), refus)).isInstanceOf(ServletException.class);
        MessageAudit e = entreePubliee();
        assertThat(e.outcome()).isEqualTo("403");
        assertThat(e.actorRole()).isEqualTo("MAGISTRAT");
    }

    @Test void paths_outside_the_business_scope_are_not_journaled() throws Exception {
        filtre.doFilter(new MockHttpServletRequest("GET", "/actuator/health"), new MockHttpServletResponse(), new MockFilterChain());
        verify(publicateur, never()).publier(any(), any());
    }

    @Test void a_journal_failure_never_breaks_the_response() throws Exception {
        org.mockito.Mockito.doThrow(new IllegalStateException("base indisponible")).when(publicateur).publier(any(), any());
        MockHttpServletResponse reponse = new MockHttpServletResponse();
        filtre.doFilter(new MockHttpServletRequest("GET", "/declarations"), reponse, new MockFilterChain());
        assertThat(reponse.getStatus()).isEqualTo(200);
    }

    @Test void http_methods_are_mapped_to_business_actions() {
        assertThat(JournalAccesFilter.action("GET", "/declarations/1")).isEqualTo("CONSULTATION");
        assertThat(JournalAccesFilter.action("POST", "/declarations")).isEqualTo("CREATION");
        assertThat(JournalAccesFilter.action("POST", "/declarations/1/soumission")).isEqualTo("SOUMISSION");
        assertThat(JournalAccesFilter.action("POST", "/assujettis/imports/3/validation")).isEqualTo("VALIDATION");
        assertThat(JournalAccesFilter.action("POST", "/assujettis/import")).isEqualTo("IMPORT");
        assertThat(JournalAccesFilter.action("POST", "/dossiers/5/examen")).isEqualTo("EXAMEN");
        assertThat(JournalAccesFilter.action("POST", "/dossiers/5/cloture")).isEqualTo("CLOTURE");
        assertThat(JournalAccesFilter.action("POST", "/dossiers/5/observations")).isEqualTo("OBSERVATION");
        assertThat(JournalAccesFilter.action("POST", "/mes-dossiers/5/observations/2/reponse")).isEqualTo("REPONSE");
        assertThat(JournalAccesFilter.action("POST", "/dossiers/5/transmission-parquet")).isEqualTo("TRANSMISSION_PARQUET");
        assertThat(JournalAccesFilter.action("POST", "/dossiers/5/ecarts/7/decision")).isEqualTo("DECISION_ECART");
        assertThat(JournalAccesFilter.action("POST", "/interne/assujettis/identite")).isEqualTo("CONSULTATION");
        assertThat(JournalAccesFilter.action("POST", "/interne/rapprochements")).isEqualTo("RAPPROCHEMENT");
        assertThat(JournalAccesFilter.action("PATCH", "/declarations/1/brouillon")).isEqualTo("MODIFICATION");
        assertThat(JournalAccesFilter.action("PUT", "/declarations/1/revenus/2")).isEqualTo("MODIFICATION");
        assertThat(JournalAccesFilter.action("PUT", "/parametres-legaux/DELAI_REPONSE_OBSERVATION")).isEqualTo("PARAMETRE_LEGAL");
        assertThat(JournalAccesFilter.action("DELETE", "/declarations/1/revenus/2")).isEqualTo("SUPPRESSION");
    }

    @Test void account_administration_and_password_actions_are_named() {
        assertThat(JournalAccesFilter.action("POST", "/auth/users")).isEqualTo("CREATION");
        assertThat(JournalAccesFilter.action("PUT", "/auth/users/4/statut")).isEqualTo("STATUT_COMPTE");
        assertThat(JournalAccesFilter.action("PUT", "/auth/users/4/role")).isEqualTo("ROLE_COMPTE");
        assertThat(JournalAccesFilter.action("PUT", "/auth/users/4/ressort")).isEqualTo("RESSORT_COMPTE");
        assertThat(JournalAccesFilter.action("PUT", "/auth/users/4/mot-de-passe")).isEqualTo("REINITIALISATION_MOT_DE_PASSE");
        assertThat(JournalAccesFilter.action("DELETE", "/auth/users/4/mfa")).isEqualTo("REINITIALISATION_MFA");
        assertThat(JournalAccesFilter.action("POST", "/auth/mot-de-passe/oubli")).isEqualTo("MOT_DE_PASSE_OUBLIE");
        assertThat(JournalAccesFilter.action("POST", "/auth/mot-de-passe/reinitialisation"))
            .isEqualTo("REINITIALISATION_MOT_DE_PASSE");
        assertThat(JournalAccesFilter.action("POST", "/auth/mot-de-passe/initial")).isEqualTo("CHANGEMENT_MOT_DE_PASSE");
    }
}
