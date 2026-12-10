package ma.ensa.dop.workflow.entity;

/**
 * S25 - Juridiction compétente pour le contrôle d'une déclaration : la Cour des comptes ou une Cour régionale
 * des comptes. Mêmes codes que le ressort des magistrats (auth-service) et des assujettis (assujettis-service).
 */
public enum Ressort {
    COUR_DES_COMPTES("Cour des comptes"),
    CRC_RABAT("Cour régionale des comptes de Rabat"),
    CRC_CASABLANCA("Cour régionale des comptes de Casablanca"),
    CRC_FES("Cour régionale des comptes de Fès"),
    CRC_MARRAKECH("Cour régionale des comptes de Marrakech");

    private final String libelle;

    Ressort(String libelle) { this.libelle = libelle; }

    public String libelle() { return libelle; }

    /** Ressort lu dans le JWT d'un magistrat ; null si absent ou inconnu (aucun dossier accessible). */
    public static Ressort depuisCode(String code) {
        if (code == null) return null;
        for (Ressort r : values()) if (r.name().equals(code)) return r;
        return null;
    }
}
