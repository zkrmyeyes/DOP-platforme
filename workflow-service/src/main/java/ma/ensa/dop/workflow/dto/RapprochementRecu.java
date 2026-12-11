package ma.ensa.dop.workflow.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import ma.ensa.dop.workflow.entity.Correspondance;
import ma.ensa.dop.workflow.entity.Ecart;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.SourceAdministration;
import ma.ensa.dop.workflow.entity.TypeEcart;

import java.util.List;

/**
 * S31 - Résultat du rapprochement d'une déclaration déposée, envoyé par reconciliation-service
 * (POST /interne/rapprochements, compte de service) : les administrations interrogées et les écarts trouvés entre la
 * déclaration et ce qu'elles connaissent de l'agent. Aucun écart : la déclaration concorde avec ces sources.
 */
public record RapprochementRecu(
    @NotNull @Positive Long declarationId,
    @NotBlank @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") @Size(max = 40) String numeroDepot,
    @NotNull Ressort ressort,
    @NotEmpty @Size(max = 3) List<@NotNull SourceAdministration> sources,
    @NotNull @Size(max = RapprochementRecu.ECARTS_MAX) List<@NotNull @Valid EcartRecu> ecarts) {

    /** Au-delà, le rapprochement est manifestement faux (données de test corrompues) : refusé. */
    public static final int ECARTS_MAX = 100;

    /** Un écart : l'administration, sa nature, comment l'agent a été reconnu, la référence et le détail. */
    public record EcartRecu(
        @NotNull SourceAdministration source,
        @NotNull TypeEcart type,
        @NotNull Correspondance correspondance,
        @NotBlank @Size(max = Ecart.REFERENCE_MAX) String reference,
        @NotBlank @Size(max = Ecart.DETAIL_MAX) String detail) {}
}
