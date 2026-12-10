package ma.ensa.dop.audit.dto;

import ma.ensa.dop.audit.entity.AuditEvent;

import java.time.Instant;

/** Entrée telle que la voit l'administrateur : qui, quoi, quand, d'où, résultat ; aucun contenu métier. */
public record AuditEventResponse(long sequence, Instant occurredAt, String actor, String actorRole, String action,
                                 String resource, String outcome, String sourceIp, String service, String details,
                                 String previousHash, String hash) {
    public static AuditEventResponse from(AuditEvent e) {
        return new AuditEventResponse(e.getSeqNo(), e.getOccurredAt(), e.getActor(), e.getActorRole(), e.getAction(),
                e.getResource(), e.getOutcome(), e.getSourceIp(), e.getService(), e.getDetails(),
                e.getPreviousHash(), e.getHash());
    }
}
