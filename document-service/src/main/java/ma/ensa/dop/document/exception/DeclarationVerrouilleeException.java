package ma.ensa.dop.document.exception;

public class DeclarationVerrouilleeException extends RuntimeException {
    public DeclarationVerrouilleeException() { super("Déclaration déjà soumise : les pièces ne peuvent plus être modifiées"); }
}
