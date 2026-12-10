package ma.ensa.dop.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import ma.ensa.dop.workflow.entity.Observation;

/** S28 - Réponse du déclarant à une observation (chiffrée au repos). */
public record ReponseRequest(@NotBlank @Size(min = 3, max = Observation.TEXTE_MAX) String texte) {}
