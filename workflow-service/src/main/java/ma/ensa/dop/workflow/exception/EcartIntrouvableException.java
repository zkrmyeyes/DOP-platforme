package ma.ensa.dop.workflow.exception;

/** 404 : écart inexistant OU hors du dossier indiqué (l'existence n'est pas révélée). */
public class EcartIntrouvableException extends RuntimeException {
    public EcartIntrouvableException() { super("Écart introuvable"); }
}
