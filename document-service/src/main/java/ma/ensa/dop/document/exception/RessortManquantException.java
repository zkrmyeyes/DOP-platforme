package ma.ensa.dop.document.exception;

/**
 * S54 - 403 : magistrat sans ressort dans son jeton ; l'administrateur doit lui en affecter un.
 * Même règle et même message que declaration-service et workflow-service.
 */
public class RessortManquantException extends RuntimeException {
    public RessortManquantException() {
        super("Aucun ressort n'est affecté à ce compte magistrat : demander à l'administrateur de l'affecter");
    }
}
