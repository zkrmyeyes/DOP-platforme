package ma.ensa.dop.declaration.dto;

import jakarta.validation.constraints.NotNull;
import ma.ensa.dop.declaration.entity.TypeDeclaration;

import java.time.LocalDate;

/**
 * Création d'un brouillon : seul le type est obligatoire.
 * S66 : "dateCessation" (facultative à la création, obligatoire au dépôt) n'est admise que pour une CESSATION.
 */
public record CreateDeclarationRequest(@NotNull TypeDeclaration type, LocalDate dateCessation) {}
