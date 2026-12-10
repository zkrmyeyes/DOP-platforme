package ma.ensa.dop.audit.amqp;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** S67 - Entrée de journal envoyée par un service (contrat JSON, voir docs/evenements.md). */
public record AuditMessage(
    @NotBlank @Size(max = 50) String service,
    @NotBlank @Size(max = 255) String actor,
    @Size(max = 30) String actorRole,
    @NotBlank @Size(max = 100) String action,
    @NotBlank @Size(max = 255) String resource,
    @Size(max = 10) String outcome,
    @Size(max = 45) String sourceIp,
    @NotNull Instant occurredAt,
    @Size(max = 2000) String details) {
}
