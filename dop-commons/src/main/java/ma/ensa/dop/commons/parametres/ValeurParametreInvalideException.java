package ma.ensa.dop.commons.parametres;

/** 400 : valeur hors des bornes du paramètre. */
public class ValeurParametreInvalideException extends RuntimeException {
    public ValeurParametreInvalideException(DefinitionParametre d) {
        super(d.libelle() + " : la valeur doit être comprise entre " + d.min() + " et " + d.max() + " " + d.unite().libelle());
    }
}
