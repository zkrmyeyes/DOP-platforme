package ma.ensa.dop.notification.amqp;

import ma.ensa.dop.commons.evenements.LecteurAnnonces;
import ma.ensa.dop.commons.evenements.RappelEcheance;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import ma.ensa.dop.notification.service.NotificationService;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * S38/S71/S37 - Une notification par annonce ; S32 - une notification pour les magistrats du ressort ; S68 - courriel du lien de réinitialisation (sans notification). Annonce illisible ou invalide : refusée sans remise en file (DLQ de la file).
 * Annonce reçue deux fois : une seule notification (clé métier unique).
 */
@Component
public class ConsommateurAnnonces {
    private final NotificationService notifications;
    private final LecteurAnnonces lecteur;

    public ConsommateurAnnonces(NotificationService notifications, LecteurAnnonces lecteur) {
        this.notifications = notifications;
        this.lecteur = lecteur;
    }

    @RabbitListener(queues = TopologieAmqp.FILE_NOTIF_DEPOTS)
    public void depot(Message message) {
        notifications.depotConfirme(lecteur.lire(message, DepotDeclaration.class));
    }

    @RabbitListener(queues = TopologieAmqp.FILE_NOTIF_OBSERVATIONS)
    public void observation(Message message) {
        notifications.observation(lecteur.lire(message, ObservationEmise.class));
    }

    @RabbitListener(queues = TopologieAmqp.FILE_NOTIF_REINITIALISATIONS)
    public void reinitialisation(Message message) {
        notifications.lienReinitialisation(lecteur.lire(message, LienReinitialisation.class));
    }

    @RabbitListener(queues = TopologieAmqp.FILE_NOTIF_MISES_EN_DEMEURE)
    public void miseEnDemeure(Message message) {
        notifications.miseEnDemeure(lecteur.lire(message, MiseEnDemeure.class));
    }

    @RabbitListener(queues = TopologieAmqp.FILE_NOTIF_RAPPELS)
    public void rappel(Message message) {
        notifications.rappel(lecteur.lire(message, RappelEcheance.class));
    }

    /** S32 - Écarts détectés par le rapprochement : notification des magistrats du ressort. */
    @RabbitListener(queues = TopologieAmqp.FILE_NOTIF_ECARTS)
    public void ecarts(Message message) {
        notifications.ecartsDetectes(lecteur.lire(message, EcartsDetectes.class));
    }
}
