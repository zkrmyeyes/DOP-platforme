package ma.ensa.dop.reconciliation.comparaison;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Comparaisons tolérantes de textes saisis (accents, casse, ponctuation) et mise en forme des détails. */
public final class Texte {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private Texte() { }

    /** Majuscules sans accents, ponctuation remplacée par des espaces, espaces réduits : "Témara-Centre" -> "TEMARA CENTRE". */
    public static String normaliser(String texte) {
        if (texte == null) return "";
        String sansAccents = Normalizer.normalize(texte, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return sansAccents.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", " ").trim();
    }

    /** Vrai si {@code mot} (normalisé) figure dans {@code texte} (normalisé) comme suite de mots entiers. */
    public static boolean contientMots(String texte, String mot) {
        String m = normaliser(mot);
        return !m.isEmpty() && (" " + normaliser(texte) + " ").contains(" " + m + " ");
    }

    /** Immatriculation réduite à ses lettres et chiffres : "12345-A-6" et "12345 A 6" donnent "12345A6". */
    public static String plaque(String texte) {
        return normaliser(texte).replace(" ", "");
    }

    /** Même personne : nom et prénom identiques une fois normalisés, dans un ordre ou dans l'autre. */
    public static boolean memeNom(String nom1, String prenom1, String nom2, String prenom2) {
        String a = normaliser(nom1 + " " + prenom1);
        return !a.isEmpty() && (a.equals(normaliser(nom2 + " " + prenom2)) || a.equals(normaliser(prenom2 + " " + nom2)));
    }

    /** Montant en dirhams arrondi, chiffres groupés par trois : "420 000 MAD". */
    public static String dirhams(BigDecimal montant) {
        return String.format(Locale.ROOT, "%,d", montant.setScale(0, RoundingMode.HALF_UP).longValueExact())
            .replace(',', ' ') + " MAD";
    }

    public static String surface(BigDecimal m2) {
        return m2.stripTrailingZeros().toPlainString() + " m²";
    }

    public static String date(LocalDate jour) {
        return DATE.format(jour);
    }
}
