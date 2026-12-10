package ma.ensa.dop.declaration.crypto;

import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** S53 - Tests unitaires du chiffrement AES-256-GCM. */
class ChiffrementDonneesTest {
    private static final String CLE = Base64.getEncoder().encodeToString("test-only-data-key-0123456789abc".getBytes());
    private static final String AUTRE_CLE = Base64.getEncoder().encodeToString("another-test-key-0123456789abcd".getBytes());

    private final ChiffrementDonnees chiffrement = new ChiffrementDonnees(CLE);

    @Test void round_trip_keeps_the_value_including_accents() {
        String clair = "12 rue des Orangers, Marrakech – appartement n°3 é à ç";
        assertThat(chiffrement.dechiffrer(chiffrement.chiffrer(clair))).isEqualTo(clair);
    }

    @Test void ciphertext_is_versioned_and_does_not_contain_the_plain_text() {
        String chiffre = chiffrement.chiffrer("Marrakech");
        assertThat(chiffre).startsWith("v1:").doesNotContain("Marrakech");
    }

    @Test void the_same_value_gives_two_different_ciphertexts() {
        assertThat(chiffrement.chiffrer("1500000")).isNotEqualTo(chiffrement.chiffrer("1500000"));
    }

    @Test void null_stays_null() {
        assertThat(chiffrement.chiffrer(null)).isNull();
        assertThat(chiffrement.dechiffrer(null)).isNull();
    }

    @Test void a_tampered_value_is_rejected() {
        String chiffre = chiffrement.chiffrer("1500000");
        byte[] octets = Base64.getDecoder().decode(chiffre.substring(3));
        octets[octets.length - 1] ^= 1;
        String altere = "v1:" + Base64.getEncoder().encodeToString(octets);
        assertThatThrownBy(() -> chiffrement.dechiffrer(altere)).isInstanceOf(IllegalStateException.class);
    }

    @Test void another_key_cannot_read_the_data() {
        String chiffre = chiffrement.chiffrer("secret");
        assertThatThrownBy(() -> new ChiffrementDonnees(AUTRE_CLE).dechiffrer(chiffre))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test void an_unknown_format_is_rejected() {
        assertThatThrownBy(() -> chiffrement.dechiffrer("texte en clair")).isInstanceOf(IllegalStateException.class);
    }

    @Test void a_missing_or_wrong_size_key_prevents_startup() {
        assertThatThrownBy(() -> new ChiffrementDonnees("")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new ChiffrementDonnees(null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new ChiffrementDonnees("pas-du-base64!!")).isInstanceOf(IllegalStateException.class);
        String cle16 = Base64.getEncoder().encodeToString(new byte[16]);    // AES-128 : refusé, on exige AES-256
        assertThatThrownBy(() -> new ChiffrementDonnees(cle16)).isInstanceOf(IllegalStateException.class);
    }
}
