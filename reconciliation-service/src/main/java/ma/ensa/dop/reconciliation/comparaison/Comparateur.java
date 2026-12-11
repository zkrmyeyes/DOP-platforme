package ma.ensa.dop.reconciliation.comparaison;

import ma.ensa.dop.reconciliation.client.ContenuDeclaration;
import ma.ensa.dop.reconciliation.client.ContenuDeclaration.BienImmobilier;
import ma.ensa.dop.reconciliation.client.ContenuDeclaration.BienMobilier;
import ma.ensa.dop.reconciliation.connecteur.RevenusFiscaux;
import ma.ensa.dop.reconciliation.connecteur.TitreFoncier;
import ma.ensa.dop.reconciliation.connecteur.Vehicule;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * S31 - Comparaison automatique d'une déclaration avec ce que les administrations connaissent de l'agent. Règles
 * volontairement simples et tolérantes (texte libre saisi par l'agent) ; chaque bien déclaré ne couvre qu'une fiche :
 * - ANCFCC : un titre foncier acquis avant le dépôt doit correspondre à un bien immobilier déclaré dont l'adresse
 *   contient la commune du titre et dont la superficie est à 10 % près ;
 * - NARSA : un véhicule immatriculé avant le dépôt doit correspondre à un bien mobilier de catégorie VEHICULE dont la
 *   désignation contient l'immatriculation, ou la marque et le modèle ;
 * - DGI : les revenus déclarés de l'année ne doivent pas être inférieurs aux revenus imposables connus de plus de
 *   10 % (et de plus de 10 000 dirhams : les petits arrondis ne sont pas des écarts).
 * Un écart n'est pas une accusation : le magistrat le qualifie (faux positif ou confirmé, S33).
 */
@Component
public class Comparateur {
    static final BigDecimal TOLERANCE_SUPERFICIE = new BigDecimal("0.10");
    static final BigDecimal TOLERANCE_REVENUS = new BigDecimal("0.10");
    static final BigDecimal TOLERANCE_REVENUS_MIN = new BigDecimal("10000");
    private static final ZoneId MAROC = ZoneId.of("Africa/Casablanca");
    private static final String VEHICULE = "VEHICULE";

    /** ANCFCC : titres fonciers sans bien immobilier déclaré correspondant. */
    public List<Ecart> biensImmobiliers(List<Fiche<TitreFoncier>> titres, ContenuDeclaration d) {
        LocalDate depot = jourDuDepot(d);
        List<BienImmobilier> nonRapproches = new ArrayList<>(d.biensImmobiliers());
        List<Ecart> ecarts = new ArrayList<>();
        for (Fiche<TitreFoncier> fiche : titres) {
            TitreFoncier t = fiche.contenu();
            if (t.acquisLe() != null && t.acquisLe().isAfter(depot)) continue;   // acquis après le dépôt
            if (retirerPremier(nonRapproches, b -> memeBien(b, t))) continue;
            ecarts.add(new Ecart(Administration.ANCFCC, TypeEcart.BIEN_IMMOBILIER_NON_DECLARE, fiche.correspondance(),
                "Titre foncier " + t.numero(),
                "%s de %s à %s, acquis le %s (titre foncier %s). Aucun bien immobilier de la déclaration ne correspond (commune et superficie à 10 %% près)."
                    .formatted(t.nature(), Texte.surface(t.superficie()), t.commune(), dateOuInconnue(t.acquisLe()),
                        t.numero())));
        }
        return ecarts;
    }

    /** NARSA : véhicules sans bien mobilier de catégorie VEHICULE correspondant. */
    public List<Ecart> vehicules(List<Fiche<Vehicule>> vehicules, ContenuDeclaration d) {
        LocalDate depot = jourDuDepot(d);
        List<BienMobilier> nonRapproches = new ArrayList<>(d.biensMobiliers().stream()
            .filter(b -> VEHICULE.equals(b.categorie())).toList());
        List<Ecart> ecarts = new ArrayList<>();
        for (Fiche<Vehicule> fiche : vehicules) {
            Vehicule v = fiche.contenu();
            if (v.immatriculeLe() != null && v.immatriculeLe().isAfter(depot)) continue;
            if (retirerPremier(nonRapproches, b -> memeVehicule(b, v))) continue;
            ecarts.add(new Ecart(Administration.NARSA, TypeEcart.VEHICULE_NON_DECLARE, fiche.correspondance(),
                "Immatriculation " + v.immatriculation(),
                "%s %s immatriculé le %s (%s). Aucun véhicule de la déclaration ne correspond (immatriculation, ou marque et modèle)."
                    .formatted(v.marque(), v.modele(), dateOuInconnue(v.immatriculeLe()), v.immatriculation())));
        }
        return ecarts;
    }

    /** DGI : revenus déclarés nettement inférieurs aux revenus imposables connus pour la même année. */
    public List<Ecart> revenus(Optional<RevenusFiscaux> connus, ContenuDeclaration d) {
        if (connus.isEmpty()) return List.of();
        RevenusFiscaux fisc = connus.get();
        BigDecimal declares = d.revenus().stream().map(ContenuDeclaration.Revenu::montantAnnuel)
            .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal tolerance = fisc.revenusImposables().multiply(TOLERANCE_REVENUS).max(TOLERANCE_REVENUS_MIN);
        BigDecimal manque = fisc.revenusImposables().subtract(declares);
        if (manque.compareTo(tolerance) <= 0) return List.of();
        return List.of(new Ecart(Administration.DGI, TypeEcart.REVENUS_SOUS_DECLARES,
            Correspondance.CIN, "Revenus " + fisc.annee(),
            "Revenus imposables %d connus de la DGI : %s (%s). Revenus déclarés pour cette année : %s, soit %s de moins (tolérance : %s)."
                .formatted(fisc.annee(), Texte.dirhams(fisc.revenusImposables()), fisc.origine(), Texte.dirhams(declares),
                    Texte.dirhams(manque), Texte.dirhams(tolerance))));
    }

    /** Année des revenus déclarés : celle de la section revenus, sinon l'année précédant la déclaration. */
    public static Optional<Integer> anneeDesRevenus(ContenuDeclaration d) {
        if (d.anneeRevenus() != null) return Optional.of(d.anneeRevenus());
        return Optional.ofNullable(d.anneeReference()).map(a -> a - 1);
    }

    static boolean memeBien(BienImmobilier b, TitreFoncier t) {
        if (b.superficie() == null || t.superficie() == null || t.superficie().signum() <= 0) return false;
        BigDecimal ecart = b.superficie().subtract(t.superficie()).abs();
        return Texte.contientMots(b.adresse(), t.commune())
            && ecart.compareTo(t.superficie().multiply(TOLERANCE_SUPERFICIE)) <= 0;
    }

    static boolean memeVehicule(BienMobilier b, Vehicule v) {
        String plaque = Texte.plaque(v.immatriculation());
        return (!plaque.isEmpty() && Texte.plaque(b.designation()).contains(plaque))
            || (Texte.contientMots(b.designation(), v.marque()) && Texte.contientMots(b.designation(), v.modele()));
    }

    private static <T> boolean retirerPremier(List<T> liste, Predicate<T> critere) {
        for (int i = 0; i < liste.size(); i++) {
            if (critere.test(liste.get(i))) {
                liste.remove(i);
                return true;
            }
        }
        return false;
    }

    private static LocalDate jourDuDepot(ContenuDeclaration d) {
        return d.soumiseLe() == null ? LocalDate.now(MAROC) : LocalDate.ofInstant(d.soumiseLe(), MAROC);
    }

    private static String dateOuInconnue(LocalDate jour) {
        return jour == null ? "(date inconnue)" : Texte.date(jour);
    }
}
