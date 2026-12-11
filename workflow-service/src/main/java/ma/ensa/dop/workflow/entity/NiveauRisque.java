package ma.ensa.dop.workflow.entity;

/**
 * S34 - Niveau du score de risque d'une déclaration (scoring-service) : faible sous 40, moyen de 40 à 69, élevé à
 * partir de 70. Aide à ordonner les contrôles (S35) ; il ne vaut pas décision.
 */
public enum NiveauRisque {
    FAIBLE("Faible"),
    MOYEN("Moyen"),
    ELEVE("Élevé");

    private final String libelle;

    NiveauRisque(String libelle) { this.libelle = libelle; }

    public String libelle() { return libelle; }
}
