package ma.ensa.dop.document.amqp;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import ma.ensa.dop.document.recepisse.DepotDeclaration;
import ma.ensa.dop.document.service.RecepisseService;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Set;

/**
 * S24 - Chaque dépôt annoncé par declaration-service ("declaration.soumise") reçoit aussitôt son récépissé.
 * Message illisible ou invalide : refusé sans remise en file (DLQ dop.document.recepisses.dlq).
 * Message reçu deux fois : sans effet, le récépissé du dépôt existe déjà.
 */
@Component
public class ConsommateurDepots {
    private final RecepisseService recepisses;
    private final ObjectMapper json;
    private final Validator validateur;

    public ConsommateurDepots(RecepisseService recepisses, ObjectMapper json, Validator validateur) {
        this.recepisses = recepisses;
        this.json = json;
        this.validateur = validateur;
    }

    @RabbitListener(queues = TopologieAmqp.FILE_RECEPISSES)
    public void recevoir(Message message) {
        DepotDeclaration depot;
        try {
            depot = json.readValue(message.getBody(), DepotDeclaration.class);
        } catch (IOException e) {
            throw new AmqpRejectAndDontRequeueException("Annonce de dépôt illisible", e);
        }
        Set<ConstraintViolation<DepotDeclaration>> erreurs = validateur.validate(depot);
        if (!erreurs.isEmpty())
            throw new AmqpRejectAndDontRequeueException("Annonce de dépôt invalide : " + erreurs.iterator().next().getPropertyPath());
        recepisses.obtenir(depot);
    }
}
