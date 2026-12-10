package ma.ensa.dop.audit.amqp;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import ma.ensa.dop.audit.service.AuditService;
import ma.ensa.dop.audit.service.Contexte;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Set;

/**
 * S62 / S67 - Consomme les entrées de journal publiées par les services (file "dop.audit") et les ajoute
 * à la chaîne de hachages. Message illisible ou invalide : refusé sans remise en file, donc envoyé en DLQ.
 * Message déjà reçu (même identifiant) : ignoré, le relais des émetteurs pouvant renvoyer un message.
 */
@Component
public class ConsommateurAudit {
    private static final Logger log = LoggerFactory.getLogger(ConsommateurAudit.class);

    private final AuditService journal;
    private final ObjectMapper json;
    private final Validator validateur;

    public ConsommateurAudit(AuditService journal, ObjectMapper json, Validator validateur) {
        this.journal = journal;
        this.json = json;
        this.validateur = validateur;
    }

    @RabbitListener(queues = TopologieAudit.FILE)
    public void recevoir(Message message) {
        AuditMessage m;
        try {
            m = json.readValue(message.getBody(), AuditMessage.class);
        } catch (IOException e) {
            throw new AmqpRejectAndDontRequeueException("Entrée de journal illisible", e);
        }
        Set<ConstraintViolation<AuditMessage>> erreurs = validateur.validate(m);
        if (!erreurs.isEmpty()) {
            throw new AmqpRejectAndDontRequeueException("Entrée de journal invalide : " + erreurs.iterator().next().getPropertyPath());
        }
        String identifiant = message.getMessageProperties().getMessageId();
        Contexte contexte = new Contexte(m.service(), m.actorRole(), m.sourceIp(), m.outcome(), identifiant);
        if (journal.append(m.actor(), m.action(), m.resource(), m.details(), contexte, m.occurredAt()).isEmpty()) {
            log.debug("Entrée de journal {} déjà enregistrée : doublon ignoré", identifiant);
        }
    }
}
