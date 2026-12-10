package ma.ensa.dop.commons.evenements;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class RappelEcheanceTest {
    private static final ValidatorFactory FABRIQUE = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATEUR = FABRIQUE.getValidator();
    private static final LocalDate ECHEANCE = LocalDate.of(2026, 12, 20);
    private static final Instant LE = Instant.parse("2026-12-10T07:00:00Z");

    @AfterAll static void fermer() { FABRIQUE.close(); }

    @Test void each_deadline_has_its_own_reference_and_the_recipient_is_normalised() {
        RappelEcheance initiale = RappelEcheance.declarationInitiale(5, " Sara@Test.MA ", ECHEANCE, LE);
        RappelEcheance cessation = RappelEcheance.cessation(7, "sara@test.ma", ECHEANCE, LE);
        RappelEcheance reponse = RappelEcheance.reponseObservation(12, 7, "DOP-2026-000007", "sara@test.ma", ECHEANCE, LE);
        RappelEcheance regularisation = RappelEcheance.regularisation(12, 7, "DOP-2026-000007", "sara@test.ma",
            ECHEANCE, LE);

        assertThat(initiale).isEqualTo(new RappelEcheance("declaration-initiale:5:2026-12-20",
            RappelEcheance.Nature.DECLARATION_INITIALE, "sara@test.ma", ECHEANCE, null, null, LE));
        assertThat(cessation).isEqualTo(new RappelEcheance("cessation:7:2026-12-20",
            RappelEcheance.Nature.DECLARATION_CESSATION, "sara@test.ma", ECHEANCE, 7L, null, LE));
        assertThat(reponse).isEqualTo(new RappelEcheance("observation:12", RappelEcheance.Nature.REPONSE_OBSERVATION,
            "sara@test.ma", ECHEANCE, 7L, "DOP-2026-000007", LE));
        assertThat(regularisation).isEqualTo(new RappelEcheance("regularisation:12",
            RappelEcheance.Nature.REGULARISATION, "sara@test.ma", ECHEANCE, 7L, "DOP-2026-000007", LE));
        assertThat(VALIDATEUR.validate(initiale)).isEmpty();
        assertThat(VALIDATEUR.validate(regularisation)).isEmpty();
    }

    @Test void an_incomplete_or_malformed_reminder_is_rejected() {
        RappelEcheance sansDestinataire = new RappelEcheance("observation:12", RappelEcheance.Nature.REPONSE_OBSERVATION,
            null, ECHEANCE, 7L, null, LE);
        RappelEcheance referenceLibre = new RappelEcheance("Observation 12", RappelEcheance.Nature.REPONSE_OBSERVATION,
            "sara@test.ma", ECHEANCE, 7L, "12345", LE);

        assertThat(sansDestinataire.destinataire()).isNull();
        assertThat(VALIDATEUR.validate(sansDestinataire)).extracting(v -> v.getPropertyPath().toString())
            .containsExactly("destinataire");
        assertThat(VALIDATEUR.validate(referenceLibre)).extracting(v -> v.getPropertyPath().toString())
            .containsExactlyInAnyOrder("reference", "numeroDepot");
    }
}
