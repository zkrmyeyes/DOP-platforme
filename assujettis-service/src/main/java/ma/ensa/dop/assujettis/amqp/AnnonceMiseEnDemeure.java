package ma.ensa.dop.assujettis.amqp;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.time.Instant;
import java.util.Locale;

/** S74 - Annonce "dossier.mise-en-demeure" (workflow-service) : seules les références sont lues. */
public record AnnonceMiseEnDemeure(
    @NotNull @Positive Long observationId,
    @NotBlank @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") String numeroDepot,
    @NotBlank @Email String declarantEmail,
    @NotNull Instant miseEnDemeureLe) {

    public AnnonceMiseEnDemeure {
        if (declarantEmail != null) declarantEmail = declarantEmail.trim().toLowerCase(Locale.ROOT);
    }
}
