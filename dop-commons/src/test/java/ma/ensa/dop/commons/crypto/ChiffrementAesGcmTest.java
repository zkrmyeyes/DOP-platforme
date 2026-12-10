package ma.ensa.dop.commons.crypto;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Chiffrement AES-256-GCM partagé : format, unicité des chiffrés, intégrité et dimension des colonnes. */
class ChiffrementAesGcmTest {
    private static final String CLE = Base64.getEncoder().encodeToString("test-only-commons-key-0123456789".getBytes());

    private final ChiffrementAesGcm chiffrement = new ChiffrementAesGcm(CLE, "TEST_KEY");

    @Test void round_trip_and_versioned_format() {
        String chiffre = chiffrement.chiffrer("Observation : écart de 15 000 MAD sur le bien n°2");
        assertThat(chiffre).startsWith("v1:").doesNotContain("écart");
        assertThat(chiffrement.dechiffrer(chiffre)).isEqualTo("Observation : écart de 15 000 MAD sur le bien n°2");
        assertThat(chiffrement.chiffrer("x")).isNotEqualTo(chiffrement.chiffrer("x"));
    }

    @Test void tampered_or_foreign_data_is_rejected() {
        String chiffre = chiffrement.chiffrer("secret");
        byte[] octets = Base64.getDecoder().decode(chiffre.substring(3));
        octets[octets.length - 1] ^= 1;
        assertThatThrownBy(() -> chiffrement.dechiffrer("v1:" + Base64.getEncoder().encodeToString(octets)))
            .isInstanceOf(IllegalStateException.class);
        String autre = Base64.getEncoder().encodeToString("another-commons-key-0123456789ab".getBytes());
        assertThatThrownBy(() -> new ChiffrementAesGcm(autre, "TEST_KEY").dechiffrer(chiffre))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test void the_error_names_the_missing_variable() {
        assertThatThrownBy(() -> new ChiffrementAesGcm("", "WORKFLOW_ENCRYPTION_KEY"))
            .isInstanceOf(IllegalStateException.class).hasMessageStartingWith("WORKFLOW_ENCRYPTION_KEY manquante");
        String cle16 = Base64.getEncoder().encodeToString(new byte[16]);
        assertThatThrownBy(() -> new ChiffrementAesGcm(cle16, "X")).isInstanceOf(IllegalStateException.class);
    }

    @Test void the_column_length_holds_the_worst_case() {
        // Pire cas pour @Size (caractères Java) : 3 octets UTF-8 par caractère ("€"), 4 octets par paire (emoji).
        for (String pire : new String[] {"€".repeat(1000), "😀".repeat(500), "é".repeat(1000)})
            assertThat(chiffrement.chiffrer(pire).length()).isLessThanOrEqualTo(ChiffrementAesGcm.longueurColonne(1000));
    }
}
