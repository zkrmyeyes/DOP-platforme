package ma.ensa.dop.workflow.exception;

/** 404 : observation inexistante ou rattachée à un autre dossier. */
public class ObservationIntrouvableException extends RuntimeException {
    public ObservationIntrouvableException() { super("Observation introuvable"); }
}
