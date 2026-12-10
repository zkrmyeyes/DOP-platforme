package ma.ensa.dop.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** S68 - Nouveau mot de passe, avec le jeton reçu par courriel. */
public record ReinitialisationRequest(@NotBlank @Size(max = 100) String jeton,
                                      @NotBlank @Size(min = 8, max = 72) String nouveauMotDePasse) {
    @Override
    public String toString() { return "ReinitialisationRequest[***]"; }
}
