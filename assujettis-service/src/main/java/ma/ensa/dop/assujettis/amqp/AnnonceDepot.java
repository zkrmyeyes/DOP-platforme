package ma.ensa.dop.assujettis.amqp;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.time.Instant;
import java.util.Locale;

/** S47 - Ce que assujettis-service lit de l'annonce "declaration.soumise" (les autres champs sont ignorés). */
public record AnnonceDepot(
    @NotNull @Positive Long declarationId,
    @NotBlank @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") String numeroDepot,
    @NotBlank @Email String declarantEmail,
    @NotBlank @Pattern(regexp = "[A-Z_]{1,40}") String type,
    @NotNull Instant soumiseLe) {

    public AnnonceDepot {
        if (declarantEmail != null) declarantEmail = declarantEmail.trim().toLowerCase(Locale.ROOT);
    }
}
