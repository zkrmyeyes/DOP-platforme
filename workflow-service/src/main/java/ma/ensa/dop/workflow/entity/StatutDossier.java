package ma.ensa.dop.workflow.entity;

/**
 * Cycle de vie d'un dossier de suivi :
 * OUVERT (S25, à la réception du dépôt) -> EN_EXAMEN (S26, un magistrat ouvre l'examen)
 * -> OBSERVATION_EMISE (S27, réponse attendue sous 60 jours) -> REPONSE_RECUE (S28) -> nouvelle observation ou CLOTURE (S30).
 * Un dossier clôturé n'est plus modifiable.
 */
public enum StatutDossier {
    OUVERT("Ouvert"),
    EN_EXAMEN("En examen"),
    OBSERVATION_EMISE("Observation émise, en attente de réponse"),
    REPONSE_RECUE("Réponse reçue"),
    CLOTURE("Clôturé");

    private final String libelle;

    StatutDossier(String libelle) { this.libelle = libelle; }

    public String libelle() { return libelle; }

    /** Statut final : plus aucune action possible sur le dossier. */
    public boolean definitif() { return this == CLOTURE; }
}
