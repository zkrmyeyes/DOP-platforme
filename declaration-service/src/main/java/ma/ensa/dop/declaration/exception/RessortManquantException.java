package ma.ensa.dop.declaration.exception;

/** S26 - 403 : magistrat sans ressort dans son jeton ; l'administrateur doit lui en affecter un. */
public class RessortManquantException extends RuntimeException {
    public RessortManquantException() {
        super("Aucun ressort n'est affecté à ce compte magistrat : demander à l'administrateur de l'affecter");
    }
}
