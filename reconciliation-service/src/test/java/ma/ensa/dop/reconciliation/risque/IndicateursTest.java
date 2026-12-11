package ma.ensa.dop.reconciliation.risque;

import ma.ensa.dop.reconciliation.client.ContenuDeclaration;
import ma.ensa.dop.reconciliation.client.ContenuDeclaration.BienImmobilier;
import ma.ensa.dop.reconciliation.client.ContenuDeclaration.BienMobilier;
import ma.ensa.dop.reconciliation.client.ContenuDeclaration.Precedente;
import ma.ensa.dop.reconciliation.client.ContenuDeclaration.Revenu;
import ma.ensa.dop.reconciliation.comparaison.Administration;
import ma.ensa.dop.reconciliation.comparaison.Correspondance;
import ma.ensa.dop.reconciliation.comparaison.Ecart;
import ma.ensa.dop.reconciliation.comparaison.TypeEcart;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** S34 - Indicateurs chiffrés d'une déclaration, envoyés à scoring-service pour son score de risque. */
class IndicateursTest {
    private static final Instant DEPOT = Instant.parse("2026-12-10T10:00:00Z");

    private static ContenuDeclaration declaration(int annee, long immobilier, long mobilier, long revenus,
                                                  Boolean horsDelai, Precedente precedente) {
        return new ContenuDeclaration(43L, "DOP-2026-000043", "agent@test.ma", "CRC_RABAT", "RENOUVELLEMENT", annee,
            DEPOT, List.of(new BienImmobilier("Rabat", BigDecimal.TEN, BigDecimal.valueOf(immobilier), "ACHAT")),
            List.of(new BienMobilier("VEHICULE", "Dacia", BigDecimal.valueOf(mobilier))), annee - 1,
            List.of(new Revenu("TRAITEMENT_SALAIRE", BigDecimal.valueOf(revenus))), horsDelai, precedente);
    }

    private static Precedente precedente(int annee, long patrimoine) {
        return new Precedente("INITIALE", annee, DEPOT.minusSeconds(86_400L * 365 * (2026 - annee)),
            BigDecimal.valueOf(patrimoine), BigDecimal.valueOf(150_000));
    }

    private static Ecart ecart(TypeEcart type, Correspondance correspondance) {
        return new Ecart(Administration.ANCFCC, type, correspondance, "Référence", "Détail");
    }

    private static BigDecimal nombre(String valeur) { return new BigDecimal(valeur); }

    @Test void discrepancies_found_by_cin_are_counted_by_nature_and_those_found_by_name_apart() {
        Indicateurs i = Indicateurs.calculer(declaration(2026, 900_000, 100_000, 200_000, false, null), List.of(
            ecart(TypeEcart.BIEN_IMMOBILIER_NON_DECLARE, Correspondance.CIN),
            ecart(TypeEcart.BIEN_IMMOBILIER_NON_DECLARE, Correspondance.CIN),
            ecart(TypeEcart.BIEN_IMMOBILIER_NON_DECLARE, Correspondance.NOM),
            ecart(TypeEcart.VEHICULE_NON_DECLARE, Correspondance.NOM),
            ecart(TypeEcart.VEHICULE_NON_DECLARE, Correspondance.CIN),
            ecart(TypeEcart.REVENUS_SOUS_DECLARES, Correspondance.CIN)));

        assertThat(i.ecartsImmobiliers()).isEqualTo(2);
        assertThat(i.ecartsVehicules()).isEqualTo(1);
        assertThat(i.ecartsRevenus()).isEqualTo(1);
        assertThat(i.ecartsParNom()).isEqualTo(2);
        assertThat(i.patrimoineSurRevenus()).isEqualByComparingTo(nombre("5.00"));   // 1 000 000 / 200 000
        assertThat(i.progressionPatrimoine()).isEqualByComparingTo(BigDecimal.ZERO);   // première déclaration
        assertThat(i.depotHorsDelai()).isFalse();
    }

    @Test void the_growth_of_assets_is_measured_in_income_of_the_period_since_the_previous_declaration() {
        // 2 ans plus tard : + 600 000 pour 200 000 de revenus par an -> 1,5 année de revenus par année écoulée
        Indicateurs i = Indicateurs.calculer(declaration(2026, 1_500_000, 100_000, 200_000, true,
            precedente(2024, 1_000_000)), List.of());
        assertThat(i.progressionPatrimoine()).isEqualByComparingTo(nombre("1.50"));
        assertThat(i.patrimoineSurRevenus()).isEqualByComparingTo(nombre("8.00"));
        assertThat(i.depotHorsDelai()).isTrue();

        // même année de référence : au moins une année ; un patrimoine en baisse donne une progression négative
        assertThat(Indicateurs.calculer(declaration(2026, 400_000, 100_000, 200_000, null, precedente(2026, 1_000_000)),
            List.of()).progressionPatrimoine()).isEqualByComparingTo(nombre("-2.50"));
        assertThat(Indicateurs.calculer(declaration(2026, 400_000, 100_000, 200_000, null, precedente(2026, 1_000_000)),
            List.of()).depotHorsDelai()).isFalse();
    }

    @Test void ratios_stay_bounded_when_the_declared_income_is_zero() {
        Indicateurs i = Indicateurs.calculer(declaration(2026, 5_000_000_000L, 0, 0, false, precedente(2025, 0)),
            List.of());
        assertThat(i.patrimoineSurRevenus()).isEqualByComparingTo(Indicateurs.RAPPORT_MAX);
        assertThat(i.progressionPatrimoine()).isEqualByComparingTo(Indicateurs.RAPPORT_MAX);

        Indicateurs pauvre = Indicateurs.calculer(declaration(2026, 0, 0, 0, false, null), List.of());
        assertThat(pauvre.patrimoineSurRevenus()).isEqualByComparingTo(BigDecimal.ZERO);

        // revenus de 500 dirhams : divisés par le plancher de 1 000
        assertThat(Indicateurs.calculer(declaration(2026, 10_000, 0, 500, false, null), List.of())
            .patrimoineSurRevenus()).isEqualByComparingTo(nombre("10.00"));
    }

    @Test void missing_amounts_are_ignored() {
        ContenuDeclaration d = new ContenuDeclaration(43L, "DOP-2026-000043", "agent@test.ma", "CRC_RABAT", "INITIALE",
            2026, DEPOT, List.of(new BienImmobilier("Rabat", null, null, null)),
            List.of(new BienMobilier("VEHICULE", "Dacia", null)), 2025,
            List.of(new Revenu("TRAITEMENT_SALAIRE", null), new Revenu("FONCIER", BigDecimal.valueOf(100_000))),
            null, new Precedente("INITIALE", 2025, DEPOT, null, null));
        Indicateurs i = Indicateurs.calculer(d, List.of());
        assertThat(i.patrimoineSurRevenus()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(i.progressionPatrimoine()).isEqualByComparingTo(BigDecimal.ZERO);
    }
}
