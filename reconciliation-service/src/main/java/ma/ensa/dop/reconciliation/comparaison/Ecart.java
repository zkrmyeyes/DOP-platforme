package ma.ensa.dop.reconciliation.comparaison;

/**
 * S31 - Un écart entre la déclaration et une administration : ce qu'elle connaît de l'agent et que la déclaration ne
 * montre pas. {@code reference} (200 caractères au plus) et {@code detail} (1 000 au plus) sont lus par le magistrat.
 */
public record Ecart(Administration source, TypeEcart type, Correspondance correspondance, String reference,
                    String detail) {
    public static final int REFERENCE_MAX = 200;
    public static final int DETAIL_MAX = 1000;

    public Ecart {
        reference = tronquer(reference, REFERENCE_MAX);
        detail = tronquer(detail, DETAIL_MAX);
    }

    private static String tronquer(String texte, int max) {
        return texte.length() <= max ? texte : texte.substring(0, max - 1) + "…";
    }
}
