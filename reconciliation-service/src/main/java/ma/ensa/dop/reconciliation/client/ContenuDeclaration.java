package ma.ensa.dop.reconciliation.client;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * S31 - Biens et revenus d'une déclaration déposée, lus dans declaration-service (GET /interne/declarations/{id}/
 * rapprochement) : rien d'autre (ni bénéficiaires, ni pièces). Gardés en mémoire le temps de la comparaison.
 */
public record ContenuDeclaration(
    Long declarationId, String numeroDepot, String declarantEmail, String ressort, String type,
    Integer anneeReference, Instant soumiseLe,
    List<BienImmobilier> biensImmobiliers, List<BienMobilier> biensMobiliers,
    Integer anneeRevenus, List<Revenu> revenus) {

    public ContenuDeclaration {
        biensImmobiliers = biensImmobiliers == null ? List.of() : biensImmobiliers;
        biensMobiliers = biensMobiliers == null ? List.of() : biensMobiliers;
        revenus = revenus == null ? List.of() : revenus;
    }

    public record BienImmobilier(String adresse, BigDecimal superficie, BigDecimal valeur, String modeAcquisition) {}

    public record BienMobilier(String categorie, String designation, BigDecimal valeurEstimee) {}

    public record Revenu(String categorie, BigDecimal montantAnnuel) {}
}
