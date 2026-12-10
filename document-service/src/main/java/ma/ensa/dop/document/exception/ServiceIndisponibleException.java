package ma.ensa.dop.document.exception;

/** Un service dont dépend la requête ne répond pas : 503, l'utilisateur peut réessayer. */
public class ServiceIndisponibleException extends RuntimeException {
    public ServiceIndisponibleException(String message) { super(message); }
}
