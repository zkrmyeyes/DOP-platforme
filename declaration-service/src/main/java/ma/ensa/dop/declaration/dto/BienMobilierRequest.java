package ma.ensa.dop.declaration.dto;

import jakarta.validation.constraints.*;
import ma.ensa.dop.declaration.entity.CategorieBienMobilier;

import java.math.BigDecimal;

/** S16 - Saisie d'un bien mobilier : catégorie, désignation et valeur estimée, tous obligatoires. */
public record BienMobilierRequest(
    @NotNull
    CategorieBienMobilier categorie,

    @NotBlank @Size(max = 300)
    String designation,                     // ex. "Voiture Dacia Logan 2021"

    @NotNull @DecimalMin(value = "0.0", inclusive = false, message = "doit être supérieur à 0")
    @Digits(integer = 15, fraction = 2)
    BigDecimal valeurEstimee) {}            // MAD
