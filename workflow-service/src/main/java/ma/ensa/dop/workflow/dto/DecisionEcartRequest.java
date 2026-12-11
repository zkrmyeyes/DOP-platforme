package ma.ensa.dop.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import ma.ensa.dop.workflow.entity.DecisionEcart;
import ma.ensa.dop.workflow.entity.StatutEcart;

/** S33 - Qualification d'un écart par le magistrat : FAUX_POSITIF ou CONFIRME, avec son motif (chiffré au repos). */
public record DecisionEcartRequest(@NotNull StatutEcart decision,
                                   @NotBlank @Size(min = 3, max = DecisionEcart.MOTIF_MAX) String motif) {}
