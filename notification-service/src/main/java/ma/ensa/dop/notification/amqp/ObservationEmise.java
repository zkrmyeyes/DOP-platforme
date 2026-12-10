package ma.ensa.dop.notification.amqp;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

/** S71 - Annonce "dossier.observation.emise" (workflow-service) : délai de réponse, jamais le texte de l'observation. */
public record ObservationEmise(
    @NotNull @Positive Long dossierId,
    @NotNull @Positive Long declarationId,
    @NotBlank @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") String numeroDepot,
    @NotBlank @Email String declarantEmail,
    @NotNull @Positive Long observationId,
    @NotNull Instant emiseLe,
    @Positive int delaiJours,
    @NotNull LocalDate echeance) {

    public ObservationEmise {
        if (declarantEmail != null) declarantEmail = declarantEmail.trim().toLowerCase(Locale.ROOT);
    }
}
