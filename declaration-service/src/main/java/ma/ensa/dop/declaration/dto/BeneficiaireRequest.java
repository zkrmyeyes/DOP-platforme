package ma.ensa.dop.declaration.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import ma.ensa.dop.declaration.entity.LienParente;

import java.time.LocalDate;

/** S18 - Saisie d'un conjoint ou d'un enfant mineur : tous les champs sont obligatoires. */
public record BeneficiaireRequest(
    @NotNull
    LienParente lienParente,

    @NotBlank @Size(max = 100)
    String nom,

    @NotBlank @Size(max = 100)
    String prenom,

    @NotNull @Past(message = "doit être dans le passé")
    LocalDate dateNaissance) {}             // format ISO : 2015-04-23
