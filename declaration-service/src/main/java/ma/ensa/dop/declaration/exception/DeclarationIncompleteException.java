package ma.ensa.dop.declaration.exception;

import java.util.List;
import java.util.Map;

/** S19 - La déclaration ne peut pas être déposée : la liste indique ce qui manque (champ + message). */
public class DeclarationIncompleteException extends RuntimeException {
    private final transient List<Map<String, String>> manquants;

    public DeclarationIncompleteException(List<Map<String, String>> manquants) {
        super("Déclaration incomplète");
        this.manquants = List.copyOf(manquants);
    }

    public List<Map<String, String>> getManquants() { return manquants; }
}
