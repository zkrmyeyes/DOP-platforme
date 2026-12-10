package ma.ensa.dop.commons.parametres;

/** 404 : aucun paramètre légal de ce code dans ce service. */
public class ParametreInconnuException extends RuntimeException {
    public ParametreInconnuException(String code) { super("Paramètre légal inconnu : " + code); }
}
