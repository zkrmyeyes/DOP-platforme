package ma.ensa.dop.audit.amqp;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * S62 - File du journal d'audit et sa file de lettres mortes (DLQ). Un message illisible ou invalide, ou qui
 * échoue 3 fois, part dans "dop.audit.dlq" pour examen au lieu de bloquer la file.
 * Mêmes noms et mêmes arguments que dans dop-commons (TopologieAmqp) : les garder identiques.
 */
@Configuration
public class TopologieAudit {
    public static final String ECHANGE = "dop.evenements";
    public static final String ECHANGE_LETTRES_MORTES = "dop.evenements.dlx";
    public static final String FILE = "dop.audit";
    public static final String FILE_DLQ = "dop.audit.dlq";

    @Bean TopicExchange dopEvenements() {
        return ExchangeBuilder.topicExchange(ECHANGE).durable(true).build();
    }

    @Bean TopicExchange dopEvenementsLettresMortes() {
        return ExchangeBuilder.topicExchange(ECHANGE_LETTRES_MORTES).durable(true).build();
    }

    @Bean Queue dopFileAudit() {
        return QueueBuilder.durable(FILE).deadLetterExchange(ECHANGE_LETTRES_MORTES).deadLetterRoutingKey(FILE_DLQ).build();
    }

    @Bean Queue dopFileAuditDlq() {
        return QueueBuilder.durable(FILE_DLQ).build();
    }

    @Bean Binding dopLiaisonAudit() {
        return BindingBuilder.bind(dopFileAudit()).to(dopEvenements()).with("audit.#");
    }

    @Bean Binding dopLiaisonAuditDlq() {
        return BindingBuilder.bind(dopFileAuditDlq()).to(dopEvenementsLettresMortes()).with(FILE_DLQ);
    }
}
