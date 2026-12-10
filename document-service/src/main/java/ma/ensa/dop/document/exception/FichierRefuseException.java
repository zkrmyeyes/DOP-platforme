package ma.ensa.dop.document.exception;

import org.springframework.http.HttpStatus;

/** Fichier refusé : type non autorisé (415), trop volumineux (413), vide ou trop de pièces (400/409). */
public class FichierRefuseException extends RuntimeException {
    private final HttpStatus statut;
    private final String fichier;

    public FichierRefuseException(HttpStatus statut, String fichier, String message) {
        super(message);
        this.statut = statut;
        this.fichier = fichier;
    }

    public HttpStatus getStatut() { return statut; }
    public String getFichier() { return fichier; }
}
