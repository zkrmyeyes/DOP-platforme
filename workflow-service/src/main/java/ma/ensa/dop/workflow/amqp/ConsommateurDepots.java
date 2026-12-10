package ma.ensa.dop.workflow.amqp;

import ma.ensa.dop.commons.evenements.LecteurAnnonces;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import ma.ensa.dop.workflow.service.DossierService;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * S25 - Chaque dépôt annoncé par declaration-service ("declaration.soumise") ouvre un dossier de suivi,
 * affecté à la juridiction compétente. Annonce illisible ou invalide (ressort absent ou inconnu compris) :
 * refusée sans remise en file (DLQ dop.workflow.dossiers.dlq). Annonce reçue deux fois : sans effet.
 */
@Component
public class ConsommateurDepots {
    private final DossierService dossiers;
    private final LecteurAnnonces lecteur;

    public ConsommateurDepots(DossierService dossiers, LecteurAnnonces lecteur) {
        this.dossiers = dossiers;
        this.lecteur = lecteur;
    }

    @RabbitListener(queues = TopologieAmqp.FILE_DOSSIERS)
    public void recevoir(Message message) {
        dossiers.ouvrir(lecteur.lire(message, DepotDeclaration.class));
    }
}
