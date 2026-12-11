package ma.ensa.dop.declaration.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * S31 - Ce que reconciliation-service compare avec les administrations (DGI, ANCFCC, NARSA) : les biens et les revenus
 * d'une déclaration déposée, sans les bénéficiaires (conjoint, enfants) ni les pièces. Servi seulement au compte de
 * service, sur le réseau interne (/interne/**), et déchiffré à la lecture comme pour le magistrat (S53).
 */
public record ContenuRapprochement(
    Long declarationId,
    String numeroDepot,
    String declarantEmail,
    String ressort,
    String type,
    Integer anneeReference,
    Instant soumiseLe,
    List<BienImmobilier> biensImmobiliers,
    List<BienMobilier> biensMobiliers,
    Integer anneeRevenus,
    List<Revenu> revenus) {

    /** Un bien immobilier déclaré : adresse (texte libre), superficie en m², valeur en dirhams. */
    public record BienImmobilier(String adresse, BigDecimal superficie, BigDecimal valeur, String modeAcquisition) {}

    /** Un bien mobilier déclaré : catégorie (VEHICULE...), désignation (texte libre), valeur estimée. */
    public record BienMobilier(String categorie, String designation, BigDecimal valeurEstimee) {}

    /** Un revenu de l'année précédant la déclaration : catégorie et montant annuel brut. */
    public record Revenu(String categorie, BigDecimal montantAnnuel) {}
}
