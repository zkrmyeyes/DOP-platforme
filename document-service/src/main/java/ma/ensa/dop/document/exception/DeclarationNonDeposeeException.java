package ma.ensa.dop.document.exception;

/** S24 - Pas de récépissé tant que la déclaration n'est pas déposée. */
public class DeclarationNonDeposeeException extends RuntimeException {
    public DeclarationNonDeposeeException() {
        super("Aucun récépissé : la déclaration n'est pas encore déposée");
    }
}
