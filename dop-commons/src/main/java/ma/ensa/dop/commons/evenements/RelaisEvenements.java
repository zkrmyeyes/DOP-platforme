package ma.ensa.dop.commons.evenements;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitOperations;
import org.springframework.scheduling.annotation.Scheduled;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

/**
 * S62 - Relais de la table d'envoi vers RabbitMQ, en ordre, avec accusé de réception du broker
 * (publisher confirms) : un événement n'est retiré de la table qu'une fois confirmé.
 * Broker indisponible : l'envoi s'arrête et reprend au passage suivant (aucune perte).
 * Un même événement peut partir deux fois (confirmation perdue) : le consommateur écarte les doublons
 * grâce à l'identifiant de message.
 */
public class RelaisEvenements {
    private static final Logger log = LoggerFactory.getLogger(RelaisEvenements.class);
    private static final long ATTENTE_CONFIRMATION_MS = 5_000;

    private final EvenementSortantRepository depot;
    private final RabbitOperations rabbit;
    private final String emetteur;
    private volatile boolean brokerJoignable = true;

    public RelaisEvenements(EvenementSortantRepository depot, RabbitOperations rabbit, String emetteur) {
        this.depot = depot;
        this.rabbit = rabbit;
        this.emetteur = emetteur;
    }

    @Scheduled(fixedDelayString = "${dop.evenements.relais.intervalle-ms:1000}",
               initialDelayString = "${dop.evenements.relais.delai-initial-ms:5000}")
    public void relayer() {
        List<EvenementSortant> lot = depot.findTop100ByOrderByIdAsc();
        for (EvenementSortant e : lot) {
            try {
                rabbit.invoke(ops -> {
                    ops.send(TopologieAmqp.ECHANGE, e.getCleRoutage(), message(e));
                    ops.waitForConfirmsOrDie(ATTENTE_CONFIRMATION_MS);
                    return null;
                });
            } catch (RuntimeException ex) {
                e.echec(ex.getMessage());
                depot.save(e);
                if (brokerJoignable) {
                    log.warn("RabbitMQ injoignable, {} événement(s) en attente : {}", lot.size(), ex.getMessage());
                }
                brokerJoignable = false;
                return;                     // on garde l'ordre : on reprendra au prochain passage
            }
            depot.delete(e);
            if (!brokerJoignable) {
                log.info("RabbitMQ de nouveau joignable : reprise de l'envoi des événements");
                brokerJoignable = true;
            }
        }
    }

    private Message message(EvenementSortant e) {
        MessageProperties p = new MessageProperties();
        p.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        p.setContentEncoding(StandardCharsets.UTF_8.name());
        p.setMessageId(e.getEvenementId());
        p.setType(e.getCleRoutage());
        p.setAppId(emetteur);
        p.setTimestamp(Date.from(e.getCreeLe()));
        p.setDeliveryMode(MessageDeliveryMode.PERSISTENT);   // survit à un redémarrage du broker
        return new Message(e.getContenu().getBytes(StandardCharsets.UTF_8), p);
    }
}
