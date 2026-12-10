package ma.ensa.dop.document.service;

import ma.ensa.dop.document.service.PieceService.FichierDechiffre;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Un fichier déchiffré se compare sur son contenu, et ne révèle ni son nom ni son contenu dans les journaux. */
class FichierDechiffreTest {

    @Test void equality_uses_the_bytes_not_the_array_reference() {
        FichierDechiffre a = new FichierDechiffre("villa.pdf", "application/pdf", new byte[] {1, 2, 3});
        FichierDechiffre b = new FichierDechiffre("villa.pdf", "application/pdf", new byte[] {1, 2, 3});
        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
        assertThat(a).isNotEqualTo(new FichierDechiffre("villa.pdf", "application/pdf", new byte[] {1, 2, 4}));
    }

    @Test void to_string_reveals_neither_name_nor_content() {
        String texte = new FichierDechiffre("villa-casablanca.pdf", "application/pdf", new byte[] {1, 2, 3}).toString();
        assertThat(texte).contains("3 octets").doesNotContain("villa");
    }
}
