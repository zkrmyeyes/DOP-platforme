package ma.ensa.dop.workflow.entity;

/** S33 - Qualification d'un écart par le magistrat ; elle peut être revue tant que le dossier n'est pas définitif. */
public enum StatutEcart {
    A_EXAMINER("À examiner"),
    FAUX_POSITIF("Faux positif"),
    CONFIRME("Confirmé");

    private final String libelle;

    StatutEcart(String libelle) { this.libelle = libelle; }

    public String libelle() { return libelle; }

    /** Une décision du magistrat : faux positif ou confirmé (jamais un retour à « à examiner »). */
    public boolean estUneDecision() { return this != A_EXAMINER; }
}
