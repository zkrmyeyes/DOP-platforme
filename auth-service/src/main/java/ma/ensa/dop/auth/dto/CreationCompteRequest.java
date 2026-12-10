package ma.ensa.dop.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ma.ensa.dop.auth.Ressort;
import ma.ensa.dop.auth.Role;

/** S48 - Création d'un compte par l'administrateur ; le ressort est exigé pour un magistrat, refusé sinon. */
public record CreationCompteRequest(@NotBlank @Email @Size(max = 254) String email, @NotNull Role role, Ressort ressort) {}
