package ma.ensa.dop.workflow;

import ma.ensa.dop.commons.crypto.ChiffrementAesGcm;
import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.Observation;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class WorkflowServiceApplicationTests {
    @Test
    void contextLoads() {
    }

    @Test
    void encrypted_columns_are_large_enough_for_the_longest_allowed_text() {
        assertThat(ChiffrementAesGcm.longueurColonne(Dossier.MOTIF_MAX)).isLessThanOrEqualTo(Dossier.COLONNE_MOTIF);
        assertThat(ChiffrementAesGcm.longueurColonne(Observation.TEXTE_MAX)).isLessThanOrEqualTo(Observation.COLONNE_TEXTE);
    }
}
