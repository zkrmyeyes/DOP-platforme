package ma.ensa.dop.commons.evenements;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;

import java.io.IOException;
import java.util.Set;

/**
 * Lecture d'une annonce reçue de RabbitMQ par un consommateur : JSON vers record, puis contrôle des contraintes
 * (jakarta.validation). Une annonce illisible ou invalide est refusée SANS remise en file : elle part dans la file
 * de lettres mortes du consommateur, où elle peut être examinée, au lieu de boucler indéfiniment.
 */
public class LecteurAnnonces {
    private final ObjectMapper json;
    private final Validator validateur;

    public LecteurAnnonces(ObjectMapper json, Validator validateur) {
        this.json = json;
        this.validateur = validateur;
    }

    public <T> T lire(Message message, Class<T> type) {
        T annonce;
        try {
            annonce = json.readValue(message.getBody(), type);
        } catch (IOException e) {
            throw new AmqpRejectAndDontRequeueException("Annonce illisible (" + type.getSimpleName() + ")", e);
        }
        if (annonce == null) throw new AmqpRejectAndDontRequeueException("Annonce vide (" + type.getSimpleName() + ")");
        Set<ConstraintViolation<T>> erreurs = validateur.validate(annonce);
        if (!erreurs.isEmpty())
            throw new AmqpRejectAndDontRequeueException("Annonce invalide (" + type.getSimpleName() + ") : "
                + erreurs.iterator().next().getPropertyPath());
        return annonce;
    }
}
