package ma.ensa.dop.document.service;

import ma.ensa.dop.document.service.RecepisseService.RecepisseDechiffre;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Un récépissé déchiffré se compare sur son contenu et ne vide pas le PDF dans les journaux. */
class RecepisseDechiffreTest {

    @Test void equality_uses_the_bytes_and_to_string_hides_the_pdf() {
        RecepisseDechiffre a = new RecepisseDechiffre("REC-2026-7K3M9Q2XHD", "recepisse.pdf", new byte[] {'%', 'P', 'D', 'F'});
        RecepisseDechiffre b = new RecepisseDechiffre("REC-2026-7K3M9Q2XHD", "recepisse.pdf", new byte[] {'%', 'P', 'D', 'F'});
        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
        assertThat(a).isNotEqualTo(new RecepisseDechiffre("REC-2026-7K3M9Q2XHD", "recepisse.pdf", new byte[] {'%'}));
        assertThat(a.toString()).contains("REC-2026-7K3M9Q2XHD").contains("4 octets").doesNotContain("%PDF");
    }
}
