package ma.ensa.dop.workflow.exception;

import ma.ensa.dop.workflow.entity.StatutDossier;

/** 409 : l'action demandée n'est pas possible dans le statut actuel du dossier. */
public class TransitionInterditeException extends RuntimeException {
    private final StatutDossier statut;

    public TransitionInterditeException(StatutDossier statut, String message) {
        super(message);
        this.statut = statut;
    }

    public static TransitionInterditeException dossierDefinitif(StatutDossier statut) {
        return new TransitionInterditeException(statut,
            "Dossier " + statut.libelle().toLowerCase(java.util.Locale.ROOT) + " : aucune modification n'est possible");
    }

    public StatutDossier getStatut() { return statut; }
}
