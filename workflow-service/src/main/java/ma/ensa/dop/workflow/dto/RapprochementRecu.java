package ma.ensa.dop.workflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import ma.ensa.dop.workflow.entity.Correspondance;
import ma.ensa.dop.workflow.entity.Ecart;
import ma.ensa.dop.workflow.entity.FacteurRisque;
import ma.ensa.dop.workflow.entity.NiveauRisque;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.SourceAdministration;
import ma.ensa.dop.workflow.entity.TypeEcart;

import java.math.BigDecimal;
import java.util.List;

/**
 * S31 - Résultat du rapprochement d'une déclaration déposée, envoyé par reconciliation-service
 * (POST /interne/rapprochements, compte de service) : les administrations interrogées et les écarts trouvés entre la
 * déclaration et ce qu'elles connaissent de l'agent. Aucun écart : la déclaration concorde avec ces sources.
 * S34 à S36 - {@code risque} : score de risque de la déclaration (scoring-service) et ses facteurs principaux ; absent
 * d'un résultat envoyé avant S34.
 */
public record RapprochementRecu(
    @NotNull @Positive Long declarationId,
    @NotBlank @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") @Size(max = 40) String numeroDepot,
    @NotNull Ressort ressort,
    @NotEmpty @Size(max = 3) List<@NotNull SourceAdministration> sources,
    @NotNull @Size(max = RapprochementRecu.ECARTS_MAX) List<@NotNull @Valid EcartRecu> ecarts,
    @Valid RisqueRecu risque) {

    /** Au-delà, le rapprochement est manifestement faux (données de test corrompues) : refusé. */
    public static final int ECARTS_MAX = 100;

    /** Un écart : l'administration, sa nature, comment l'agent a été reconnu, la référence et le détail. */
    public record EcartRecu(
        @NotNull SourceAdministration source,
        @NotNull TypeEcart type,
        @NotNull Correspondance correspondance,
        @NotBlank @Size(max = Ecart.REFERENCE_MAX) String reference,
        @NotBlank @Size(max = Ecart.DETAIL_MAX) String detail) {}

    /** S34 - Score de 0 à 100, niveau, facteurs principaux (S36, au plus un par indicateur), version du modèle. */
    public record RisqueRecu(
        @NotNull @Min(0) @Max(100) Integer score,
        @NotNull NiveauRisque niveau,
        @NotNull @Size(max = 7) List<@NotNull @Valid FacteurRecu> facteurs,
        @NotBlank @Size(max = 40) @Pattern(regexp = "[A-Za-z0-9._-]+") String modele) {}

    /** S36 - Un facteur : l'indicateur, sa valeur pour la déclaration et sa part de la hausse du risque (en %). */
    public record FacteurRecu(
        @NotNull FacteurRisque code,
        @NotNull @DecimalMin("-1000000") @DecimalMax("1000000") BigDecimal valeur,
        @NotNull @Min(0) @Max(100) Integer part) {}
}
