package ma.ensa.dop.commons.parametres;

/** S73 - Unité d'un paramètre légal. */
public enum Unite {
    JOURS("jours"),
    MOIS("mois"),
    ANS("ans");

    private final String libelle;

    Unite(String libelle) { this.libelle = libelle; }

    public String libelle() { return libelle; }
}
