package ma.ensa.dop.document.recepisse;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.time.Instant;
import java.util.Locale;

/**
 * S24 - Ce qu'un récépissé atteste : le dépôt d'une déclaration. Reçu de declaration-service, soit dans
 * l'événement "declaration.soumise" (RabbitMQ), soit en lisant la déclaration avec le jeton du déclarant.
 * Aucun contenu métier (biens, revenus...) : uniquement les références du dépôt.
 */
public record DepotDeclaration(
    @NotNull @Positive Long declarationId,
    @NotBlank @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") String numeroDepot,
    @NotBlank @Email String declarantEmail,
    @NotBlank @Pattern(regexp = "[A-Z_]{1,40}") String type,
    @NotNull Integer anneeReference,
    @NotNull Instant soumiseLe) {

    public DepotDeclaration {
        if (declarantEmail != null) declarantEmail = declarantEmail.trim().toLowerCase(Locale.ROOT);
    }

    /** Libellé imprimé sur le récépissé. */
    public String libelleType() {
        return switch (type) {
            case "INITIALE" -> "Déclaration initiale";
            case "RENOUVELLEMENT" -> "Déclaration de renouvellement";
            case "CESSATION" -> "Déclaration de cessation de fonctions";
            default -> type;
        };
    }
}
