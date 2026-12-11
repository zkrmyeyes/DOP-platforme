package ma.ensa.dop.workflow.entity;

/**
 * S31/S33 - Comment l'administration a relié son enregistrement à l'agent : par son CIN (sûr), ou par son seul nom
 * pour une fiche ancienne sans CIN (homonymie possible : le magistrat peut conclure au faux positif).
 */
public enum Correspondance {
    CIN("Par le CIN"),
    NOM("Par le nom seul (homonymie possible)");

    private final String libelle;

    Correspondance(String libelle) { this.libelle = libelle; }

    public String libelle() { return libelle; }
}
