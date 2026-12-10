package ma.ensa.dop.workflow.exception;

/** 400 : paramètre de requête hors des valeurs admises. */
public class ParametreInvalideException extends RuntimeException {
    private final String champ;

    public ParametreInvalideException(String champ, String message) {
        super(champ + " : " + message);
        this.champ = champ;
    }

    public String getChamp() { return champ; }
}
