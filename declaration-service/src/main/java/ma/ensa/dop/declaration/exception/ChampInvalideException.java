package ma.ensa.dop.declaration.exception;

/** Règle métier non respectée sur un champ précis (renvoyée en 400, au même format que la validation). */
public class ChampInvalideException extends RuntimeException {
    private final String champ;

    public ChampInvalideException(String champ, String message) {
        super(message);
        this.champ = champ;
    }

    public String getChamp() { return champ; }
}
