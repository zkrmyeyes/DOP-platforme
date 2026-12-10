package ma.ensa.dop.document.amqp;

import ma.ensa.dop.commons.evenements.LecteurAnnonces;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import ma.ensa.dop.document.recepisse.DepotDeclaration;
import ma.ensa.dop.document.service.RecepisseService;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * S24 - Chaque dépôt annoncé par declaration-service ("declaration.soumise") reçoit aussitôt son récépissé.
 * Message illisible ou invalide : refusé sans remise en file (DLQ dop.document.recepisses.dlq).
 * Message reçu deux fois : sans effet, le récépissé du dépôt existe déjà.
 */
@Component
public class ConsommateurDepots {
    private final RecepisseService recepisses;
    private final LecteurAnnonces lecteur;

    public ConsommateurDepots(RecepisseService recepisses, LecteurAnnonces lecteur) {
        this.recepisses = recepisses;
        this.lecteur = lecteur;
    }

    @RabbitListener(queues = TopologieAmqp.FILE_RECEPISSES)
    public void recevoir(Message message) {
        recepisses.obtenir(lecteur.lire(message, DepotDeclaration.class));
    }
}
