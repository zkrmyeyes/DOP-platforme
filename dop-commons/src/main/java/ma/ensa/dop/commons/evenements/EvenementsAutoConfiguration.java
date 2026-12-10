package ma.ensa.dop.commons.evenements;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * S62 - Active la table d'envoi, le relais vers RabbitMQ et la topologie commune dans tout service
 * qui dépend de dop-commons. Le relais est désactivable (dop.evenements.relais.actif=false), par
 * exemple dans les tests sans broker.
 */
@AutoConfiguration(before = {HibernateJpaAutoConfiguration.class, JpaRepositoriesAutoConfiguration.class})
@AutoConfigurationPackage(basePackageClasses = EvenementSortant.class)   // entité + dépôt de la table d'envoi
@EnableScheduling
public class EvenementsAutoConfiguration {

    @Bean
    PublicateurEvenements publicateurEvenements(EvenementSortantRepository depot, ObjectMapper json) {
        return new PublicateurEvenements(depot, json);
    }

    @Bean
    @ConditionalOnProperty(prefix = "dop.evenements.relais", name = "actif", havingValue = "true", matchIfMissing = true)
    RelaisEvenements relaisEvenements(EvenementSortantRepository depot, RabbitTemplate rabbit,
                                      @Value("${spring.application.name:inconnu}") String service) {
        return new RelaisEvenements(depot, rabbit, service);
    }

    // ---- Topologie : déclarée (de façon idempotente) au premier contact avec le broker ----

    @Bean
    TopicExchange dopEvenements() {
        return ExchangeBuilder.topicExchange(TopologieAmqp.ECHANGE).durable(true).build();
    }

    @Bean
    TopicExchange dopEvenementsLettresMortes() {
        return ExchangeBuilder.topicExchange(TopologieAmqp.ECHANGE_LETTRES_MORTES).durable(true).build();
    }

    /** La file du journal est aussi déclarée par les émetteurs : aucune entrée perdue si audit-service démarre après eux. */
    @Bean
    Queue dopFileAudit() {
        return QueueBuilder.durable(TopologieAmqp.FILE_AUDIT)
            .deadLetterExchange(TopologieAmqp.ECHANGE_LETTRES_MORTES)
            .deadLetterRoutingKey(TopologieAmqp.FILE_AUDIT_DLQ)
            .build();
    }

    @Bean
    Queue dopFileAuditDlq() {
        return QueueBuilder.durable(TopologieAmqp.FILE_AUDIT_DLQ).build();
    }

    @Bean
    Binding dopLiaisonAudit() {
        return BindingBuilder.bind(dopFileAudit()).to(dopEvenements()).with(TopologieAmqp.MOTIF_AUDIT);
    }

    @Bean
    Binding dopLiaisonAuditDlq() {
        return BindingBuilder.bind(dopFileAuditDlq()).to(dopEvenementsLettresMortes()).with(TopologieAmqp.FILE_AUDIT_DLQ);
    }
}
