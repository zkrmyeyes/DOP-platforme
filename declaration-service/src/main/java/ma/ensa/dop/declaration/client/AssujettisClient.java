package ma.ensa.dop.declaration.client;

/**
 * Accès à assujettis-service AVEC le jeton de l'agent (relais du jeton) : la réponse le concerne, lui seul.
 * Lève ServiceIndisponibleException si le service ne répond pas : aucun dépôt sans vérification.
 */
public interface AssujettisClient {
    Habilitation verifier(String jetonUtilisateur, String ipClient);
}
