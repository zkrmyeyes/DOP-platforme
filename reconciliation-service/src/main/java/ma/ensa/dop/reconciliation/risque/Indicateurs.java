package ma.ensa.dop.reconciliation.risque;

import ma.ensa.dop.reconciliation.client.ContenuDeclaration;
import ma.ensa.dop.reconciliation.client.ContenuDeclaration.Precedente;
import ma.ensa.dop.reconciliation.comparaison.Correspondance;
import ma.ensa.dop.reconciliation.comparaison.Ecart;
import ma.ensa.dop.reconciliation.comparaison.TypeEcart;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * S34 - Indicateurs d'une déclaration, envoyés à scoring-service (POST /interne/score) pour son score de risque : des
 * nombres seulement, calculés à partir des écarts du rapprochement (S31), du patrimoine et des revenus déclarés, et de
 * la déclaration précédente du même agent. Ni nom, ni CIN, ni ressort ne quittent reconciliation-service.
 * <ul>
 *   <li>écarts rattachés par le CIN, par nature (titres fonciers, véhicules, revenus), et écarts rattachés par le seul
 *       nom, comptés à part (homonymie possible : ils pèsent moins) ;</li>
 *   <li>patrimoine sur revenus : biens immobiliers et mobiliers déclarés, en années de revenus déclarés ;</li>
 *   <li>progression du patrimoine : hausse depuis la déclaration précédente, rapportée aux revenus de la période
 *       (au-dessus de 1, les revenus déclarés n'expliquent pas la hausse) ; 0 pour une première déclaration ;</li>
 *   <li>dépôt hors délai (après l'échéance légale).</li>
 * </ul>
 */
public record Indicateurs(int ecartsImmobiliers, int ecartsVehicules, int ecartsRevenus, int ecartsParNom,
                          BigDecimal patrimoineSurRevenus, BigDecimal progressionPatrimoine, boolean depotHorsDelai) {

    /** Revenus en dessous desquels le rapport n'a plus de sens (revenus nuls) : on divise par ce plancher. */
    static final BigDecimal REVENUS_PLANCHER = new BigDecimal("1000");
    /** Bornes des rapports envoyés (le modèle ramène lui-même une valeur dans le domaine de ses profils). */
    static final BigDecimal RAPPORT_MAX = new BigDecimal("1000");

    public static Indicateurs calculer(ContenuDeclaration d, List<Ecart> ecarts) {
        BigDecimal patrimoine = patrimoine(d);
        BigDecimal revenus = somme(d.revenus().stream().map(ContenuDeclaration.Revenu::montantAnnuel));
        return new Indicateurs(
            compter(ecarts, TypeEcart.BIEN_IMMOBILIER_NON_DECLARE),
            compter(ecarts, TypeEcart.VEHICULE_NON_DECLARE),
            compter(ecarts, TypeEcart.REVENUS_SOUS_DECLARES),
            (int) ecarts.stream().filter(e -> e.correspondance() == Correspondance.NOM).count(),
            rapport(patrimoine, revenus).max(BigDecimal.ZERO),
            progression(d, patrimoine, revenus),
            Boolean.TRUE.equals(d.horsDelai()));
    }

    private static int compter(List<Ecart> ecarts, TypeEcart type) {
        return (int) ecarts.stream().filter(e -> e.type() == type && e.correspondance() == Correspondance.CIN).count();
    }

    static BigDecimal patrimoine(ContenuDeclaration d) {
        return somme(d.biensImmobiliers().stream().map(ContenuDeclaration.BienImmobilier::valeur))
            .add(somme(d.biensMobiliers().stream().map(ContenuDeclaration.BienMobilier::valeurEstimee)));
    }

    /** Hausse du patrimoine depuis la précédente / (revenus annuels x années écoulées, au moins une). */
    private static BigDecimal progression(ContenuDeclaration d, BigDecimal patrimoine, BigDecimal revenus) {
        Precedente p = d.precedente();
        if (p == null || p.patrimoine() == null) return BigDecimal.ZERO;
        int annees = 1;
        if (d.anneeReference() != null && p.anneeReference() != null)
            annees = Math.max(1, d.anneeReference() - p.anneeReference());
        return rapport(patrimoine.subtract(p.patrimoine()), revenus.multiply(BigDecimal.valueOf(annees)));
    }

    private static BigDecimal rapport(BigDecimal montant, BigDecimal revenus) {
        BigDecimal r = montant.divide(revenus.max(REVENUS_PLANCHER), 2, RoundingMode.HALF_UP);
        return r.max(RAPPORT_MAX.negate()).min(RAPPORT_MAX);
    }

    private static BigDecimal somme(Stream<BigDecimal> montants) {
        return montants.filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
