package ma.ensa.dop.assujettis.dto;

import jakarta.validation.constraints.NotNull;
import ma.ensa.dop.assujettis.entity.Categorie;

/** S69 - Changement de catégorie d'un assujetti. */
public record CategorieRequest(@NotNull Categorie categorie) {}
