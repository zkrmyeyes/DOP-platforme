package ma.ensa.dop.commons.parametres;

import jakarta.validation.constraints.NotNull;

/** S73 - Nouvelle valeur d'un paramètre légal (bornes contrôlées par sa définition). */
public record ModificationParametre(@NotNull Integer valeur) { }
