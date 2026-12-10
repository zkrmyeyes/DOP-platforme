package ma.ensa.dop.audit.service;

/**
 * S67 - Contexte d'une entrée de journal : service émetteur, rôle de l'acteur, IP d'origine, résultat
 * (code HTTP) et identifiant du message reçu de RabbitMQ (pour écarter un doublon). Tous facultatifs.
 */
public record Contexte(String service, String actorRole, String sourceIp, String outcome, String sourceEventId) {
    public static final Contexte AUCUN = new Contexte(null, null, null, null, null);
}
