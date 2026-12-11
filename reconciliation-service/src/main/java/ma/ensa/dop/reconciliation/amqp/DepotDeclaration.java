package ma.ensa.dop.reconciliation.amqp;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.util.Locale;

/**
 * S31 - Annonce d'un dépôt ("declaration.soumise", publiée par declaration-service) : seules les références utiles au
 * rapprochement sont lues (les autres champs sont ignorés). Aucun contenu de la déclaration n'y figure.
 */
public record DepotDeclaration(
    @NotNull @Positive Long declarationId,
    @NotBlank @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") String numeroDepot,
    @NotBlank @Email String declarantEmail,
    @NotBlank @Pattern(regexp = "[A-Z_]{1,30}") String ressort) {

    public DepotDeclaration {
        if (declarantEmail != null) declarantEmail = declarantEmail.trim().toLowerCase(Locale.ROOT);
    }
}
