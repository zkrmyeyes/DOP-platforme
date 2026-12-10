package ma.ensa.dop.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** S68 - Demande d'un lien de réinitialisation. */
public record MotDePasseOublieRequest(@NotBlank @Email @Size(max = 254) String email) {}
