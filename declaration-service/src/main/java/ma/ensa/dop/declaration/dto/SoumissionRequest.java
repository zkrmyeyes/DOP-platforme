package ma.ensa.dop.declaration.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

/**
 * S19 - Dépôt d'une déclaration.
 * "attestationSurLHonneur" : l'agent certifie l'exactitude et la sincérité de sa déclaration (obligatoire).
 * "version" (facultatif) : celle que le client a affichée ; si elle a changé entre-temps, 409.
 */
public record SoumissionRequest(
    @NotNull @AssertTrue(message = "vous devez certifier l'exactitude de votre déclaration")
    Boolean attestationSurLHonneur,
    Long version) {}
