package ma.ensa.dop.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import ma.ensa.dop.workflow.entity.Dossier;

/** S30 - Clôture d'un dossier : conclusion du magistrat (chiffrée au repos). */
public record ClotureRequest(@NotBlank @Size(min = 3, max = Dossier.MOTIF_MAX) String motif) {}
