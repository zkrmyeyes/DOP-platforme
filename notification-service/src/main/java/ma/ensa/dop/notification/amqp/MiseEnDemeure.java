package ma.ensa.dop.notification.amqp;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

/** S71 - Annonce "dossier.mise-en-demeure" (workflow-service) : observation restée sans réponse, délai de régularisation. */
public record MiseEnDemeure(
    @NotNull @Positive Long dossierId,
    @NotNull @Positive Long declarationId,
    @NotBlank @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") String numeroDepot,
    @NotBlank @Email String declarantEmail,
    @NotNull @Positive Long observationId,
    @NotNull LocalDate echeanceObservation,
    @NotNull Instant miseEnDemeureLe,
    @NotNull LocalDate echeanceRegularisation) {

    public MiseEnDemeure {
        if (declarantEmail != null) declarantEmail = declarantEmail.trim().toLowerCase(Locale.ROOT);
    }
}
