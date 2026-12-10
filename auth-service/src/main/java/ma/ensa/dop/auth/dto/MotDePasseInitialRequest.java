package ma.ensa.dop.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** S48 - Choix du mot de passe définitif d'un compte créé par un administrateur (jeton reçu à la connexion). */
public record MotDePasseInitialRequest(@NotBlank String mfaToken, @NotBlank @Size(min = 8, max = 72) String nouveauMotDePasse) {}
