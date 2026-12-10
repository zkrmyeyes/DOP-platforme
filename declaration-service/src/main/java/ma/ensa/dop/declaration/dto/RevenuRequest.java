package ma.ensa.dop.declaration.dto;

import jakarta.validation.constraints.*;
import ma.ensa.dop.declaration.entity.CategorieRevenu;

import java.math.BigDecimal;

/** S17 - Saisie d'un revenu de l'année précédente : les 3 champs sont obligatoires. */
public record RevenuRequest(
    @NotNull
    CategorieRevenu categorie,

    @NotBlank @Size(max = 300)
    String source,                          // organisme payeur, locataire, société...

    @NotNull @DecimalMin(value = "0.0", inclusive = false, message = "doit être supérieur à 0")
    @Digits(integer = 15, fraction = 2)
    BigDecimal montantAnnuel) {}            // MAD
