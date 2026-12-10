package ma.ensa.dop.workflow.exception;

/** 404 : dossier inexistant OU hors du ressort du magistrat (l'existence n'est pas révélée). */
public class DossierIntrouvableException extends RuntimeException {
    public DossierIntrouvableException() { super("Dossier introuvable"); }
}
