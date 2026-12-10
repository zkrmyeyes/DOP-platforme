package ma.ensa.dop.assujettis.entity;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * S69 - Catégorie d'assujetti (FR-07, art. 2 de la loi 54-06) : populations soumises à la déclaration
 * obligatoire du patrimoine, telles que les présente la Cour des comptes (agents publics et élus).
 * Les codes servent à l'import CSV et à l'API ; les libellés à l'affichage.
 */
public enum Categorie {
    FONCTIONNAIRE_ETAT("Fonctionnaire ou agent de l'État"),
    AGENT_COLLECTIVITE_TERRITORIALE("Agent d'une collectivité territoriale"),
    AGENT_ETABLISSEMENT_PUBLIC("Agent d'un établissement ou d'une entreprise publics"),
    ELU_COLLECTIVITE_TERRITORIALE("Élu d'un conseil de collectivité territoriale"),
    ELU_CHAMBRE_PROFESSIONNELLE("Élu d'une chambre professionnelle");

    private final String libelle;

    Categorie(String libelle) { this.libelle = libelle; }

    public String libelle() { return libelle; }

    /** Lecture tolérante (casse, espaces) d'un code saisi dans un fichier CSV. */
    public static Optional<Categorie> lire(String valeur) {
        if (valeur == null) return Optional.empty();
        String code = valeur.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(c -> c.name().equals(code)).findFirst();
    }

    public static String codesAcceptes() {
        return Arrays.stream(values()).map(Enum::name).collect(Collectors.joining(", "));
    }
}
