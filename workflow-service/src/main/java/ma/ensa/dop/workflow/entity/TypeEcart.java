package ma.ensa.dop.workflow.entity;

/** S31 - Nature d'un écart entre une déclaration et une administration. */
public enum TypeEcart {
    BIEN_IMMOBILIER_NON_DECLARE("Bien immobilier non déclaré"),
    VEHICULE_NON_DECLARE("Véhicule non déclaré"),
    REVENUS_SOUS_DECLARES("Revenus inférieurs à ceux connus de l'administration fiscale");

    private final String libelle;

    TypeEcart(String libelle) { this.libelle = libelle; }

    public String libelle() { return libelle; }
}
