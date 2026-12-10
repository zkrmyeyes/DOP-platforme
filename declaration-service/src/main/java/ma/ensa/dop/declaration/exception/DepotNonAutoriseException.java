package ma.ensa.dop.declaration.exception;

import org.springframework.http.HttpStatus;

/**
 * S70 - Dépôt refusé : l'agent ne figure pas sur la liste des assujettis (403), ou sa liste n'est pas encore
 * validée par l'autorité de tutelle (409, il pourra déposer après la validation).
 */
public class DepotNonAutoriseException extends RuntimeException {
    private final HttpStatus statut;

    private DepotNonAutoriseException(HttpStatus statut, String message) {
        super(message);
        this.statut = statut;
    }

    public static DepotNonAutoriseException horsListe() {
        return new DepotNonAutoriseException(HttpStatus.FORBIDDEN,
            "Vous ne figurez pas sur la liste des assujettis : dépôt impossible. "
                + "Si vous pensez qu'il s'agit d'une erreur, contactez l'autorité de tutelle.");
    }

    public static DepotNonAutoriseException listeNonValidee() {
        return new DepotNonAutoriseException(HttpStatus.CONFLICT,
            "La liste des assujettis qui vous concerne n'est pas encore validée par l'autorité de tutelle : "
                + "votre déclaration reste en brouillon, le dépôt sera possible après la validation.");
    }

    public HttpStatus getStatut() { return statut; }
}
