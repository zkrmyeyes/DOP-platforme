package ma.ensa.dop.assujettis.entity;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * S25/S70 - Juridiction compétente pour l'agent : Cour des comptes ou cour régionale des comptes de son ressort
 * territorial. Mêmes codes que le ressort des magistrats dans auth-service (claim "ressort" du JWT).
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

    public static Optional<Ressort> lire(String valeur) {
        if (valeur == null) return Optional.empty();
        String code = valeur.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(r -> r.name().equals(code)).findFirst();
    }

    public static String codesAcceptes() {
        return Arrays.stream(values()).map(Enum::name).collect(Collectors.joining(", "));
    }
}
