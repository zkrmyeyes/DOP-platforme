package ma.ensa.dop.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import ma.ensa.dop.workflow.entity.Observation;

/** S27 - Texte de l'observation (chiffré au repos). */
public record ObservationRequest(@NotBlank @Size(min = 3, max = Observation.TEXTE_MAX) String texte) {}
