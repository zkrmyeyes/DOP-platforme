package ma.ensa.dop.assujettis.exception;

public class ListeDejaValideeException extends RuntimeException {
    public ListeDejaValideeException() { super("Cette liste est déjà validée"); }
}
