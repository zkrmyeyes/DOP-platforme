package ma.ensa.dop.assujettis.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** S31 - Demande d'identité d'un agent par son adresse de compte (corps de requête : jamais dans l'URL ni le journal). */
public record DemandeIdentite(@NotBlank @Email @Size(max = 254) String email) {}
