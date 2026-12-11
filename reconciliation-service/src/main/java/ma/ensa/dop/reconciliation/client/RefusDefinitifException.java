package ma.ensa.dop.reconciliation.client;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;

/**
 * S31 - Le dépôt ne peut pas être rapproché, et ne le pourra pas en réessayant : agent ou déclaration introuvable,
 * résultat refusé par workflow-service. L'annonce part en file de lettres mortes pour examen, sans nouvel essai.
 */
public class RefusDefinitifException extends AmqpRejectAndDontRequeueException {
    public RefusDefinitifException(String message) { super(message); }
}
