package ma.ensa.dop.workflow.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import ma.ensa.dop.workflow.entity.Dossier;

/** S72 - Transmission au parquet : motif du magistrat (chiffré au repos). */
public record TransmissionRequest(@NotBlank @Size(min = 3, max = Dossier.MOTIF_MAX) String motif) {}
