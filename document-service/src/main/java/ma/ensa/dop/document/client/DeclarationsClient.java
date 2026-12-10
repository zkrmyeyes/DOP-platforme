package ma.ensa.dop.document.client;

import java.util.Optional;

/**
 * Accès à declaration-service AVEC le jeton de l'utilisateur (relais du jeton) : c'est declaration-service
 * qui décide si l'utilisateur peut voir la déclaration. Vide = introuvable ou pas à lui.
 */
public interface DeclarationsClient {
    Optional<DeclarationResume> trouver(long declarationId, String jetonUtilisateur, String ipClient);

    /**
     * S46 - Déclarant d'une déclaration DÉPOSÉE du ressort du magistrat appelant (GET /declarations/examen/{id},
     * avec son jeton). Vide = introuvable, brouillon ou autre ressort : declaration-service en décide.
     */
    Optional<String> declarantEnExamen(long declarationId, String jetonMagistrat, String ipClient);
}
