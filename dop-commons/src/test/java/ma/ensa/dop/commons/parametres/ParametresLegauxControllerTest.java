package ma.ensa.dop.commons.parametres;

import ma.ensa.dop.commons.journal.JournalAccesFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.TestingAuthenticationToken;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** S73 - Contrôleur commun : lecture, modification tracée (ancienne -> nouvelle valeur), réponses d'erreur. */
class ParametresLegauxControllerTest {
    private static final Instant MAINTENANT = Instant.parse("2026-12-10T10:00:00Z");
    private static final DefinitionParametre REGULARISATION = new DefinitionParametre("DELAI_REGULARISATION",
        "Délai de régularisation après une mise en demeure", Unite.JOURS, 60, 0, 365, "Loi n° 54-06");

    private final ParametreLegalRepository depot = mock(ParametreLegalRepository.class);
    private final ParametresLegaux parametres = new ParametresLegaux(List.of(REGULARISATION), depot,
        Clock.fixed(MAINTENANT, ZoneOffset.UTC));
    private final ParametresLegauxController controleur = new ParametresLegauxController(parametres);

    @Test void a_change_is_returned_and_described_for_the_audit_trail() {
        ParametreLegal existant = new ParametreLegal("DELAI_REGULARISATION", 60, MAINTENANT.minusSeconds(3600), "a@test.ma");
        when(depot.findById("DELAI_REGULARISATION")).thenReturn(Optional.of(existant));
        when(depot.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        MockHttpServletRequest requete = new MockHttpServletRequest();

        ParametreLegalResponse r = controleur.modifier("DELAI_REGULARISATION", new ModificationParametre(45),
            new TestingAuthenticationToken(" Admin@Test.ma ", null), requete);

        assertThat(r.valeur()).isEqualTo(45);
        assertThat(r.modifie()).isTrue();
        assertThat(r.modifieLe()).isEqualTo(MAINTENANT);
        assertThat(existant.getModifiePar()).isEqualTo("admin@test.ma");
        assertThat(requete.getAttribute(JournalAccesFilter.ATTRIBUT_DETAILS)).isEqualTo("DELAI_REGULARISATION : 60 -> 45 jours");
    }

    @Test void the_list_shows_the_value_in_force() {
        when(depot.findAllById(any())).thenReturn(List.of());
        assertThat(controleur.lister()).extracting(ParametreLegalResponse::valeur).containsExactly(60);
    }

    @Test void errors_have_readable_answers() {
        assertThatThrownBy(() -> parametres.modifier("INCONNU", 1, "a")).isInstanceOf(ParametreInconnuException.class);
        assertThat(controleur.inconnu(new ParametreInconnuException("INCONNU")).getStatusCode().value()).isEqualTo(404);
        assertThat(controleur.horsBornes(new ValeurParametreInvalideException(REGULARISATION)).getStatusCode().value()).isEqualTo(400);
        assertThat(controleur.concurrence().getStatusCode().value()).isEqualTo(409);
        assertThat(controleur.concurrence().getBody()).containsKey("error");
    }

    @Test void definitions_are_checked_at_startup() {
        assertThatThrownBy(() -> new DefinitionParametre("minuscule", "x", Unite.JOURS, 1, 0, 2, "r"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DefinitionParametre("CODE_OK", " ", Unite.JOURS, 1, 0, 2, "r"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DefinitionParametre("CODE_OK", "x", Unite.MOIS, 5, 0, 2, "r"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(new ModificationParametre(3).valeur()).isEqualTo(3);
    }

    @Test @SuppressWarnings("unchecked")
    void the_auto_configuration_builds_the_service_from_the_declared_definitions() {
        ObjectProvider<DefinitionParametre> definitions = mock(ObjectProvider.class);
        when(definitions.orderedStream()).thenReturn(Stream.of(REGULARISATION));
        ObjectProvider<Clock> horloge = mock(ObjectProvider.class);
        when(horloge.getIfAvailable(any())).thenReturn(Clock.fixed(MAINTENANT, ZoneOffset.UTC));
        ParametresLegaux construit = new ParametresLegauxAutoConfiguration().parametresLegaux(definitions, depot, horloge);
        when(depot.findById("DELAI_REGULARISATION")).thenReturn(Optional.empty());
        assertThat(construit.valeur("DELAI_REGULARISATION")).isEqualTo(60);
    }
}
