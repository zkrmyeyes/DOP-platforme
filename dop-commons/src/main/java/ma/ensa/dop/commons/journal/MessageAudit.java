package ma.ensa.dop.commons.journal;

import java.time.Instant;

/**
 * S67 - Une entrée du journal des accès, envoyée à audit-service (clé "audit.<service>").
 * Qui (actor, actorRole), quoi (action, resource), quand (occurredAt), d'où (sourceIp), avec quel résultat
 * (outcome = code HTTP). Jamais de contenu métier : ni corps de requête, ni réponse, ni paramètres.
 * Contrat JSON partagé avec audit-service (voir docs/evenements.md).
 */
public record MessageAudit(
    String service,
    String actor,
    String actorRole,
    String action,
    String resource,
    String outcome,
    String sourceIp,
    Instant occurredAt,
    String details) {

    /** Acteur des actions déclenchées par une tâche planifiée (aucune requête HTTP, aucun utilisateur). */
    public static final String SYSTEME = "systeme";
    /** Résultat d'une action système menée à bien (les accès HTTP portent leur code de réponse). */
    public static final String SUCCES = "SUCCES";

    /**
     * S29 - Entrée de journal d'une action menée par le service lui-même (ex. : mise en demeure automatique) :
     * acteur "systeme", sans rôle ni IP. Comme pour les accès : identifiants techniques uniquement dans details.
     */
    public static MessageAudit systeme(String service, String action, String resource, Instant quand, String details) {
        return new MessageAudit(service, SYSTEME, null, action, resource, SUCCES, null, quand, details);
    }
}
