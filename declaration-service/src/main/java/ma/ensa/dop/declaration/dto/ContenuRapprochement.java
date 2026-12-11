package ma.ensa.dop.declaration.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * S31 - Ce que reconciliation-service compare avec les administrations (DGI, ANCFCC, NARSA) : les biens et les revenus
 * d'une déclaration déposée, sans les bénéficiaires (conjoint, enfants) ni les pièces. Servi seulement au compte de
 * service, sur le réseau interne (/interne/**), et déchiffré à la lecture comme pour le magistrat (S53).
 * S34 - Pour le score de risque (évolution du patrimoine) : dépôt hors délai, et totaux de la déclaration déposée
 * précédente du même agent ({@code precedente}, absente pour une première déclaration).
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
    List<Revenu> revenus,
    boolean horsDelai,
    DeclarationPrecedente precedente) {

    /** Un bien immobilier déclaré : adresse (texte libre), superficie en m², valeur en dirhams. */
    public record BienImmobilier(String adresse, BigDecimal superficie, BigDecimal valeur, String modeAcquisition) {}

    /** Un bien mobilier déclaré : catégorie (VEHICULE...), désignation (texte libre), valeur estimée. */
    public record BienMobilier(String categorie, String designation, BigDecimal valeurEstimee) {}

    /** Un revenu de l'année précédant la déclaration : catégorie et montant annuel brut. */
    public record Revenu(String categorie, BigDecimal montantAnnuel) {}

    /**
     * S34 - Déclaration déposée précédente : date de dépôt, patrimoine (biens immobiliers et mobiliers, en dirhams) et
     * revenus annuels déclarés. Des totaux seulement, jamais le détail.
     */
    public record DeclarationPrecedente(String type, Integer anneeReference, Instant soumiseLe, BigDecimal patrimoine,
                                        BigDecimal revenus) {}
}
