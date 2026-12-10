package ma.ensa.dop.auth.security;

import ma.ensa.dop.auth.Role;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MfaPolicyTest {

    @Test
    void par_defaut_magistrats_et_administrateurs() {
        MfaPolicy p = new MfaPolicy("MAGISTRAT,ADMIN");
        assertThat(p.obligatoirePour(Role.MAGISTRAT)).isTrue();
        assertThat(p.obligatoirePour(Role.ADMIN)).isTrue();
        assertThat(p.obligatoirePour(Role.DECLARANT)).isFalse();
        assertThat(p.obligatoirePour(Role.AUTORITE_TUTELLE)).isFalse();
        assertThat(p.obligatoirePour(null)).isFalse();
    }

    @Test
    void la_liste_tolere_espaces_casse_et_virgules_vides() {
        MfaPolicy p = new MfaPolicy(" magistrat , ,Admin,AUTORITE_TUTELLE ");
        assertThat(p.rolesObligatoires()).containsExactlyInAnyOrder(Role.MAGISTRAT, Role.ADMIN, Role.AUTORITE_TUTELLE);
    }

    @Test
    void un_role_inconnu_empeche_le_demarrage() {
        assertThatThrownBy(() -> new MfaPolicy("MAGISTRAT,ADMINN"))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("ADMINN");
    }
}
