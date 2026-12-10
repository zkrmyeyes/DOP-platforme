package ma.ensa.dop.assujettis.amqp;

import ma.ensa.dop.assujettis.service.TableauDeBordService;
import ma.ensa.dop.commons.evenements.LecteurAnnonces;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * S74 - Chaque mise en demeure annoncée par workflow-service est notée pour le tableau de bord de conformité.
 * Annonce illisible ou invalide : refusée sans remise en file (DLQ dop.assujettis.mises-en-demeure.dlq).
 */
@Component
public class ConsommateurMisesEnDemeure {
    private final TableauDeBordService tableau;
    private final LecteurAnnonces lecteur;

    public ConsommateurMisesEnDemeure(TableauDeBordService tableau, LecteurAnnonces lecteur) {
        this.tableau = tableau;
        this.lecteur = lecteur;
    }

    @RabbitListener(queues = TopologieAmqp.FILE_TABLEAU_MISES_EN_DEMEURE)
    public void recevoir(Message message) {
        tableau.noterMiseEnDemeure(lecteur.lire(message, AnnonceMiseEnDemeure.class));
    }
}
