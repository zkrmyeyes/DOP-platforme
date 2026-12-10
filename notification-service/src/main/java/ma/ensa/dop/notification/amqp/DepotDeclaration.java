package ma.ensa.dop.notification.amqp;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.time.Instant;
import java.util.Locale;

/** S38 - Annonce "declaration.soumise" : seules les références du dépôt sont lues. */
public record DepotDeclaration(
    @NotNull @Positive Long declarationId,
    @NotBlank @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") String numeroDepot,
    @NotBlank @Email String declarantEmail,
    @NotNull Instant soumiseLe) {

    public DepotDeclaration {
        if (declarantEmail != null) declarantEmail = declarantEmail.trim().toLowerCase(Locale.ROOT);
    }
}
