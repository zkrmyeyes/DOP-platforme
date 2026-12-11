package ma.ensa.dop.reconciliation.risque;

import java.math.BigDecimal;
import java.util.List;

/**
 * S34/S36 - Score de risque d'une déclaration, calculé par scoring-service : de 0 à 100, son niveau (FAIBLE, MOYEN,
 * ELEVE), ses facteurs principaux (code de l'indicateur, valeur, part de la hausse du risque en %) et la version du
 * modèle. Transmis tel quel à workflow-service avec le résultat du rapprochement.
 */
public record Risque(Integer score, String niveau, List<Facteur> facteurs, String modele) {
    public Risque {
        facteurs = facteurs == null ? List.of() : List.copyOf(facteurs);
    }

    public record Facteur(String code, BigDecimal valeur, Integer part) {}
}
