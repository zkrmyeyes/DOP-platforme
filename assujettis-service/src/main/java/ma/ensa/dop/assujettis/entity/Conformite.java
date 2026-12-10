package ma.ensa.dop.assujettis.entity;

/** S47 - Situation d'un assujetti au regard de son obligation de déclaration. */
public enum Conformite {
    DEPOSEE("Déclaration déposée"),
    EN_ATTENTE("En attente, dans le délai"),
    EN_RETARD("Non déposée, délai dépassé");

    private final String libelle;
    Conformite(String libelle) { this.libelle = libelle; }
    public String libelle() { return libelle; }
}
