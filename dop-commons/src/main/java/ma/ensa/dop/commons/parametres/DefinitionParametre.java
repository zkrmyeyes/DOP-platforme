package ma.ensa.dop.commons.parametres;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * S73 - Un paramètre légal que l'administrateur peut modifier sans toucher au code : valeur par défaut conforme
 * à la loi (surchargeable dans application.yml), bornes acceptées et texte de référence.
 * Chaque service déclare les siens comme beans ; ils sont servis par ParametresLegauxController.
 */
public record DefinitionParametre(String code, String libelle, Unite unite, int defaut, int min, int max,
                                  String reference) {
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{1,59}");

    public DefinitionParametre {
        if (code == null || !CODE.matcher(code).matches())
            throw new IllegalArgumentException("Code de paramètre invalide : " + code);
        if (libelle == null || libelle.isBlank())
            throw new IllegalArgumentException("Libellé manquant pour " + code);
        Objects.requireNonNull(unite, "unite");
        if (min > max || defaut < min || defaut > max)
            throw new IllegalArgumentException("Valeur par défaut de " + code + " hors de ses bornes [" + min + ", " + max + "]");
    }

    public boolean accepte(int valeur) { return valeur >= min && valeur <= max; }
}
