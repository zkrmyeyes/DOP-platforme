package ma.ensa.dop.assujettis.amqp;

import ma.ensa.dop.assujettis.service.ConformiteService;
import ma.ensa.dop.commons.evenements.LecteurAnnonces;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * S47 - Chaque dépôt annoncé par declaration-service est noté pour l'indicateur de conformité.
 * Annonce illisible ou invalide : refusée sans remise en file (DLQ dop.assujettis.depots.dlq).
 * Annonce reçue deux fois : sans effet.
 */
@Component
public class ConsommateurDepots {
    private final ConformiteService conformite;
    private final LecteurAnnonces lecteur;

    public ConsommateurDepots(ConformiteService conformite, LecteurAnnonces lecteur) {
        this.conformite = conformite;
        this.lecteur = lecteur;
    }

    @RabbitListener(queues = TopologieAmqp.FILE_CONFORMITE)
    public void recevoir(Message message) {
        conformite.noterDepot(lecteur.lire(message, AnnonceDepot.class));
    }
}
