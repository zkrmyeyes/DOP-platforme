package ma.ensa.dop.commons.parametres;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ParametresLegauxTest {
    private static final Instant MAINTENANT = Instant.parse("2026-12-10T10:00:00Z");
    private static final DefinitionParametre REPONSE = new DefinitionParametre("DELAI_REPONSE_OBSERVATION",
        "Délai de réponse à une observation", Unite.JOURS, 60, 0, 365, "Loi n° 54-06");

    private final ParametreLegalRepository depot = mock(ParametreLegalRepository.class);
    private final ParametresLegaux parametres = new ParametresLegaux(List.of(REPONSE), depot,
        Clock.fixed(MAINTENANT, ZoneOffset.UTC));

    @Test void the_default_applies_until_an_administrator_changes_it() {
        when(depot.findById("DELAI_REPONSE_OBSERVATION")).thenReturn(Optional.empty());
        assertThat(parametres.valeur("DELAI_REPONSE_OBSERVATION")).isEqualTo(60);

        when(depot.findById("DELAI_REPONSE_OBSERVATION"))
            .thenReturn(Optional.of(new ParametreLegal("DELAI_REPONSE_OBSERVATION", 45, MAINTENANT, "admin@test.ma")));
        assertThat(parametres.valeur("DELAI_REPONSE_OBSERVATION")).isEqualTo(45);
    }

    @Test void a_change_returns_the_previous_value_for_the_audit_trail() {
        when(depot.findById("DELAI_REPONSE_OBSERVATION")).thenReturn(Optional.empty());
        when(depot.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));

        ParametresLegaux.Modification m = parametres.modifier("DELAI_REPONSE_OBSERVATION", 30, "admin@test.ma");

        assertThat(m.ancienneValeur()).isEqualTo(60);
        assertThat(m.parametre().valeur()).isEqualTo(30);
        assertThat(m.parametre().defaut()).isEqualTo(60);
        assertThat(m.parametre().modifie()).isTrue();
        assertThat(m.parametre().modifieLe()).isEqualTo(MAINTENANT);
    }

    @Test void values_outside_the_bounds_and_unknown_codes_are_refused() {
        assertThatThrownBy(() -> parametres.modifier("DELAI_REPONSE_OBSERVATION", 366, "admin@test.ma"))
            .isInstanceOf(ValeurParametreInvalideException.class)
            .hasMessage("Délai de réponse à une observation : la valeur doit être comprise entre 0 et 365 jours");
        assertThatThrownBy(() -> parametres.modifier("DELAI_REPONSE_OBSERVATION", -1, "admin@test.ma"))
            .isInstanceOf(ValeurParametreInvalideException.class);
        assertThatThrownBy(() -> parametres.valeur("INCONNU")).isInstanceOf(ParametreInconnuException.class);
        verify(depot, never()).saveAndFlush(any());
    }

    @Test void definitions_are_checked_at_startup() {
        assertThatThrownBy(() -> new DefinitionParametre("delai", "Délai", Unite.JOURS, 60, 0, 365, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DefinitionParametre("DELAI", "Délai", Unite.JOURS, 400, 0, 365, null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ParametresLegaux(List.of(REPONSE, REPONSE), depot, Clock.systemUTC()))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test void the_list_shows_the_value_in_force_and_the_default() {
        when(depot.findAllById(any())).thenReturn(
            List.of(new ParametreLegal("DELAI_REPONSE_OBSERVATION", 45, MAINTENANT, "admin@test.ma")));
        assertThat(parametres.lister()).singleElement().satisfies(p -> {
            assertThat(p.valeur()).isEqualTo(45);
            assertThat(p.defaut()).isEqualTo(60);
            assertThat(p.unite()).isEqualTo(Unite.JOURS);
            assertThat(p.reference()).isEqualTo("Loi n° 54-06");
        });
    }
}
