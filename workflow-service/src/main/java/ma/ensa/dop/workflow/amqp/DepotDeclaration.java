package ma.ensa.dop.workflow.amqp;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import ma.ensa.dop.workflow.entity.Ressort;

import java.time.Instant;
import java.util.Locale;

/**
 * S25 - Annonce d'un dépôt ("declaration.soumise", publiée par declaration-service) : les références du dépôt,
 * la catégorie de l'agent et la juridiction compétente. Aucun contenu métier de la déclaration.
 * Un ressort absent ou inconnu rend l'annonce invalide (lettre morte) : le dossier ne serait affecté à personne.
 */
public record DepotDeclaration(
    @NotNull @Positive Long declarationId,
    @NotBlank @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") String numeroDepot,
    @NotBlank @Email String declarantEmail,
    @NotBlank @Pattern(regexp = "[A-Z_]{1,40}") String type,
    @NotNull Integer anneeReference,
    @NotNull Instant soumiseLe,
    @Pattern(regexp = "[A-Z_]{1,60}") String categorieAssujetti,
    @NotNull Ressort ressort) {

    public DepotDeclaration {
        if (declarantEmail != null) declarantEmail = declarantEmail.trim().toLowerCase(Locale.ROOT);
    }
}
