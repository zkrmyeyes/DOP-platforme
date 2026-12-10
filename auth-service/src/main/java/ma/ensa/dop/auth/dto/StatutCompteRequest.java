package ma.ensa.dop.auth.dto;

import jakarta.validation.constraints.NotNull;

/** S48 - Activation ou désactivation d'un compte. */
public record StatutCompteRequest(@NotNull Boolean actif) {}
