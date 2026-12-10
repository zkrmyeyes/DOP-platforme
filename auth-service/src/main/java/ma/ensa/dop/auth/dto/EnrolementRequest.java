package ma.ensa.dop.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** S64 - 1re connexion d'un rôle à MFA obligatoire : jeton d'enrôlement reçu à la connexion (mot de passe vérifié). */
public record EnrolementRequest(@NotBlank String mfaToken) {}
