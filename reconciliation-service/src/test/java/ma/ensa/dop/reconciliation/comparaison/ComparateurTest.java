package ma.ensa.dop.reconciliation.comparaison;

import ma.ensa.dop.reconciliation.client.ContenuDeclaration;
import ma.ensa.dop.reconciliation.client.ContenuDeclaration.BienImmobilier;
import ma.ensa.dop.reconciliation.client.ContenuDeclaration.BienMobilier;
import ma.ensa.dop.reconciliation.client.ContenuDeclaration.Revenu;
import ma.ensa.dop.reconciliation.connecteur.RevenusFiscaux;
import ma.ensa.dop.reconciliation.connecteur.TitreFoncier;
import ma.ensa.dop.reconciliation.connecteur.Vehicule;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** S31 - Règles de comparaison d'une déclaration avec les fiches des administrations. */
class ComparateurTest {
    private final Comparateur comparateur = new Comparateur();

    private static ContenuDeclaration declaration(List<BienImmobilier> immobiliers, List<BienMobilier> mobiliers,
                                                  List<Revenu> revenus) {
        return new ContenuDeclaration(43L, "DOP-2026-000043", "agent@test.ma", "CRC_RABAT", "INITIALE", 2026,
            Instant.parse("2026-12-10T10:00:00Z"), immobiliers, mobiliers, 2025, revenus, false, null);
    }

    private static BienImmobilier bien(String adresse, int superficie) {
        return new BienImmobilier(adresse, BigDecimal.valueOf(superficie), BigDecimal.valueOf(900_000), "ACHAT");
    }

    private static Fiche<TitreFoncier> titre(String numero, String commune, int superficie, String acquisLe) {
        return new Fiche<>(new TitreFoncier(numero, "ZZ90002", "Tazi", "Imane", "Terrain", commune,
            BigDecimal.valueOf(superficie), LocalDate.parse(acquisLe)), Correspondance.CIN);
    }

    private static Fiche<Vehicule> vehicule(String immatriculation, String marque, String modele) {
        return new Fiche<>(new Vehicule(immatriculation, "ZZ90003", "Berrada", "Omar", marque, modele,
            LocalDate.parse("2025-01-15")), Correspondance.CIN);
    }

    private static BienMobilier mobilier(String categorie, String designation) {
        return new BienMobilier(categorie, designation, BigDecimal.valueOf(150_000));
    }

    // ---------- ANCFCC ----------

    @Test void a_property_declared_in_the_same_town_with_a_close_area_is_reconciled() {
        ContenuDeclaration d = declaration(List.of(bien("Lotissement Al Firdaous, lot 12, TEMARA", 430)), List.of(), List.of());
        assertThat(comparateur.biensImmobiliers(List.of(titre("48213/07", "Témara", 450, "2024-03-14")), d)).isEmpty();
    }

    @Test void a_land_title_without_a_matching_declared_property_is_a_discrepancy() {
        ContenuDeclaration d = declaration(List.of(bien("Appartement, Agdal, Rabat", 95)), List.of(), List.of());

        List<Ecart> ecarts = comparateur.biensImmobiliers(List.of(
            titre("22871/03", "Rabat", 95, "2015-10-02"),
            titre("48213/07", "Témara", 450, "2024-03-14")), d);

        assertThat(ecarts).singleElement().satisfies(e -> {
            assertThat(e.source()).isEqualTo(Administration.ANCFCC);
            assertThat(e.type()).isEqualTo(TypeEcart.BIEN_IMMOBILIER_NON_DECLARE);
            assertThat(e.correspondance()).isEqualTo(Correspondance.CIN);
            assertThat(e.reference()).isEqualTo("Titre foncier 48213/07");
            assertThat(e.detail()).isEqualTo("Terrain de 450 m² à Témara, acquis le 14/03/2024 (titre foncier 48213/07). "
                + "Aucun bien immobilier de la déclaration ne correspond (commune et superficie à 10 % près).");
        });
    }

    @Test void the_area_must_be_within_ten_percent_and_the_town_a_whole_word() {
        Fiche<TitreFoncier> t = titre("48213/07", "Témara", 450, "2024-03-14");
        assertThat(comparateur.biensImmobiliers(List.of(t), declaration(List.of(bien("Témara", 400)), List.of(), List.of())))
            .hasSize(1);                                                    // 11 % de moins
        assertThat(comparateur.biensImmobiliers(List.of(t), declaration(List.of(bien("Témara", 495)), List.of(), List.of())))
            .isEmpty();                                                     // 10 % de plus
        assertThat(comparateur.biensImmobiliers(List.of(t), declaration(List.of(bien("Témaraville", 450)), List.of(), List.of())))
            .hasSize(1);
        assertThat(comparateur.biensImmobiliers(List.of(t), declaration(
            List.of(new BienImmobilier("Témara", null, null, "ACHAT")), List.of(), List.of()))).hasSize(1);
    }

    @Test void one_declared_property_covers_only_one_title_and_later_acquisitions_are_ignored() {
        ContenuDeclaration d = declaration(List.of(bien("Rabat", 100)), List.of(), List.of());
        List<Ecart> ecarts = comparateur.biensImmobiliers(List.of(
            titre("1/03", "Rabat", 100, "2010-01-01"),
            titre("2/03", "Rabat", 100, "2011-01-01"),
            titre("3/03", "Rabat", 100, "2026-12-11")), d);                // acquis après le dépôt
        assertThat(ecarts).extracting(Ecart::reference).containsExactly("Titre foncier 2/03");
    }

    @Test void a_title_found_by_name_only_is_flagged_as_a_possible_homonym() {
        Fiche<TitreFoncier> parNom = new Fiche<>(new TitreFoncier("5120/12", null, "ERRAMI", "Soufiane", "Villa", "Kénitra",
            BigDecimal.valueOf(300), LocalDate.parse("1998-09-01")), Correspondance.NOM);
        assertThat(comparateur.biensImmobiliers(List.of(parNom), declaration(List.of(), List.of(), List.of())))
            .singleElement().extracting(Ecart::correspondance).isEqualTo(Correspondance.NOM);
    }

    // ---------- NARSA ----------

    @Test void a_vehicle_is_reconciled_by_its_plate_or_by_make_and_model() {
        Fiche<Vehicule> toyota = vehicule("45678-B-6", "Toyota", "Land Cruiser");
        assertThat(comparateur.vehicules(List.of(toyota), declaration(List.of(),
            List.of(mobilier("VEHICULE", "4x4 immatriculé 45678 B 6")), List.of()))).isEmpty();
        assertThat(comparateur.vehicules(List.of(toyota), declaration(List.of(),
            List.of(mobilier("VEHICULE", "TOYOTA land-cruiser de 2025")), List.of()))).isEmpty();
    }

    @Test void a_vehicle_missing_from_the_declared_vehicles_is_a_discrepancy() {
        Fiche<Vehicule> toyota = vehicule("45678-B-6", "Toyota", "Land Cruiser");
        ContenuDeclaration d = declaration(List.of(), List.of(
            mobilier("VEHICULE", "Renault Clio"),
            mobilier("BIJOUX_OBJETS_PRECIEUX", "Montre Toyota Land Cruiser")), List.of());  // pas un véhicule

        assertThat(comparateur.vehicules(List.of(toyota), d)).singleElement().satisfies(e -> {
            assertThat(e.source()).isEqualTo(Administration.NARSA);
            assertThat(e.type()).isEqualTo(TypeEcart.VEHICULE_NON_DECLARE);
            assertThat(e.reference()).isEqualTo("Immatriculation 45678-B-6");
            assertThat(e.detail()).isEqualTo("Toyota Land Cruiser immatriculé le 15/01/2025 (45678-B-6). "
                + "Aucun véhicule de la déclaration ne correspond (immatriculation, ou marque et modèle).");
        });
    }

    // ---------- DGI ----------

    private static Optional<RevenusFiscaux> dgi(int montant) {
        return Optional.of(new RevenusFiscaux("ZZ90004", 2025, BigDecimal.valueOf(montant), "traitements et salaires"));
    }

    private static List<Revenu> revenus(int... montants) {
        return java.util.Arrays.stream(montants)
            .mapToObj(m -> new Revenu("TRAITEMENT_SALAIRE", BigDecimal.valueOf(m))).toList();
    }

    @Test void revenues_close_to_those_known_by_the_tax_office_are_not_a_discrepancy() {
        assertThat(comparateur.revenus(dgi(420_000), declaration(List.of(), List.of(), revenus(300_000, 80_000)))).isEmpty();
        assertThat(comparateur.revenus(dgi(60_000), declaration(List.of(), List.of(), revenus(50_000)))).isEmpty();
        assertThat(comparateur.revenus(Optional.empty(), declaration(List.of(), List.of(), revenus()))).isEmpty();
    }

    @Test void revenues_well_below_those_known_by_the_tax_office_are_a_discrepancy() {
        assertThat(comparateur.revenus(dgi(420_000), declaration(List.of(), List.of(), revenus(200_000, 50_000))))
            .singleElement().satisfies(e -> {
                assertThat(e.source()).isEqualTo(Administration.DGI);
                assertThat(e.type()).isEqualTo(TypeEcart.REVENUS_SOUS_DECLARES);
                assertThat(e.reference()).isEqualTo("Revenus 2025");
                assertThat(e.detail()).isEqualTo("Revenus imposables 2025 connus de la DGI : 420 000 MAD (traitements et "
                    + "salaires). Revenus déclarés pour cette année : 250 000 MAD, soit 170 000 MAD de moins (tolérance : "
                    + "42 000 MAD).");
            });
        assertThat(comparateur.revenus(dgi(60_000), declaration(List.of(), List.of(), revenus())))
            .hasSize(1);                                                    // rien déclaré
    }

    @Test void the_revenue_year_is_the_one_of_the_declaration_section_or_the_previous_year() {
        assertThat(Comparateur.anneeDesRevenus(declaration(List.of(), List.of(), List.of()))).contains(2025);
        assertThat(Comparateur.anneeDesRevenus(new ContenuDeclaration(1L, "DOP-2026-000001", "a@test.ma", "CRC_RABAT",
            "INITIALE", 2027, null, null, null, null, null, null, null))).contains(2026);
    }

    @Test void texts_are_compared_without_accents_case_or_punctuation() {
        assertThat(Texte.normaliser("Témara-Centre, l'Agdal")).isEqualTo("TEMARA CENTRE L AGDAL");
        assertThat(Texte.memeNom("Errami", "Soufiane", "ERRAMI", "soufiane")).isTrue();
        assertThat(Texte.memeNom("Errami", "Soufiane", "Soufiane", "Errami")).isTrue();
        assertThat(Texte.memeNom("Errami", "Soufiane", "Errami", "Sofiane")).isFalse();
        assertThat(Texte.plaque("12345 | A | 6")).isEqualTo("12345A6");
        assertThat(new Ecart(Administration.DGI, TypeEcart.REVENUS_SOUS_DECLARES, Correspondance.CIN, "r".repeat(250), "d")
            .reference()).hasSize(Ecart.REFERENCE_MAX);
    }
}
