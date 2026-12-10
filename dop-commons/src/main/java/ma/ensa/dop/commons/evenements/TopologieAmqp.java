package ma.ensa.dop.commons.evenements;

/**
 * S62 - Noms partagés de la topologie RabbitMQ (contrat entre services, documenté dans docs/evenements.md).
 * Un échange "topic" unique reçoit tous les événements ; chaque consommateur lie sa propre file.
 * Les messages refusés par un consommateur partent dans une file de lettres mortes (DLQ) à examiner.
 * ATTENTION : audit-service déclare les mêmes files avec les mêmes arguments ; les garder identiques.
 */
public final class TopologieAmqp {
    public static final String ECHANGE = "dop.evenements";
    public static final String ECHANGE_LETTRES_MORTES = "dop.evenements.dlx";

    /** Journal d'audit : toutes les clés "audit.<service>" y arrivent. */
    public static final String FILE_AUDIT = "dop.audit";
    public static final String FILE_AUDIT_DLQ = "dop.audit.dlq";
    public static final String MOTIF_AUDIT = "audit.#";

    private TopologieAmqp() { }

    /** Clé de routage d'une entrée de journal émise par un service. */
    public static String cleAudit(String service) { return "audit." + service; }
}
