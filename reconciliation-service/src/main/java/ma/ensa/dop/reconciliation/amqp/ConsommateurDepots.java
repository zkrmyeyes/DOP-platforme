package ma.ensa.dop.reconciliation.amqp;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import ma.ensa.dop.reconciliation.config.TopologieRapprochement;
import ma.ensa.dop.reconciliation.service.RapprochementService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * S31 - Un rapprochement par dépôt annoncé. Annonce illisible ou invalide : refusée sans nouvel essai (DLQ). Un service
 * appelé indisponible : l'exception remonte, le dépôt est retenté (voir TopologieRapprochement). Une annonce reçue deux
 * fois refait le rapprochement ; workflow-service garde le premier résultat (idempotent).
 */
@Component
public class ConsommateurDepots {
    private static final Logger log = LoggerFactory.getLogger(ConsommateurDepots.class);

    private final RapprochementService rapprochements;
    private final ObjectMapper json;
    private final Validator validateur;

    public ConsommateurDepots(RapprochementService rapprochements, ObjectMapper json, Validator validateur) {
        this.rapprochements = rapprochements;
        this.json = json;
        this.validateur = validateur;
    }

    @RabbitListener(queues = TopologieRapprochement.FILE)
    public void recevoir(Message message) {
        rapprochements.rapprocher(lire(message));
    }

    DepotDeclaration lire(Message message) {
        DepotDeclaration depot;
        try {
            depot = json.readValue(message.getBody(), DepotDeclaration.class);
        } catch (IOException e) {
            throw refus(message, "illisible");
        }
        if (depot == null || !validateur.validate(depot).isEmpty()) throw refus(message, "invalide");
        return depot;
    }

    private static AmqpRejectAndDontRequeueException refus(Message message, String raison) {
        log.warn("Annonce de dépôt {} {} : en file de lettres mortes", message.getMessageProperties().getMessageId(), raison);
        return new AmqpRejectAndDontRequeueException("Annonce de dépôt " + raison);
    }
}
