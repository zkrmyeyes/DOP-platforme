package ma.ensa.dop.declaration.exception;

/** Un service dont dépend l'opération ne répond pas : 503, l'agent réessaie plus tard. */
public class ServiceIndisponibleException extends RuntimeException {
    public ServiceIndisponibleException(String message) { super(message); }
}
