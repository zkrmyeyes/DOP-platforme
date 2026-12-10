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
}
