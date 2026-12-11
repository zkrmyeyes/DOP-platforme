package ma.ensa.dop.reconciliation.config;

import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.autoconfigure.amqp.RabbitProperties;
import org.springframework.boot.autoconfigure.amqp.RabbitRetryTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.policy.SimpleRetryPolicy;

import java.util.Map;

/**
 * S31 - File des dépôts à rapprocher et sa file de lettres mortes (DLQ). reconciliation-service n'utilise pas
 * dop-commons (pas de base de données) : mêmes noms et mêmes arguments que dans dop-commons (TopologieAmqp,
 * FILE_RAPPROCHEMENTS), à garder identiques, sinon le broker refuse la déclaration.
 * <p>
 * Un dépôt est retenté avec un délai croissant (2 s, 4 s, 8 s, 16 s, puis 30 s) tant qu'un service appelé est
 * indisponible, puis part en DLQ ; une annonce invalide, ou un dépôt dont l'agent ou la déclaration est introuvable,
 * y part tout de suite (AmqpRejectAndDontRequeueException, sans nouvel essai).
 */
@Configuration
public class TopologieRapprochement {
    public static final String ECHANGE = "dop.evenements";
    public static final String ECHANGE_LETTRES_MORTES = "dop.evenements.dlx";
    public static final String CLE_DECLARATION_SOUMISE = "declaration.soumise";
    public static final String FILE = "dop.reconciliation.depots";
    public static final String FILE_DLQ = "dop.reconciliation.depots.dlq";

    @Bean TopicExchange dopEvenements() {
        return ExchangeBuilder.topicExchange(ECHANGE).durable(true).build();
    }

    @Bean TopicExchange dopEvenementsLettresMortes() {
        return ExchangeBuilder.topicExchange(ECHANGE_LETTRES_MORTES).durable(true).build();
    }

    @Bean Queue dopFileRapprochements() {
        return QueueBuilder.durable(FILE).deadLetterExchange(ECHANGE_LETTRES_MORTES).deadLetterRoutingKey(FILE_DLQ).build();
    }

    @Bean Queue dopFileRapprochementsDlq() {
        return QueueBuilder.durable(FILE_DLQ).build();
    }

    @Bean Binding dopLiaisonRapprochements() {
        return BindingBuilder.bind(dopFileRapprochements()).to(dopEvenements()).with(CLE_DECLARATION_SOUMISE);
    }

    @Bean Binding dopLiaisonRapprochementsDlq() {
        return BindingBuilder.bind(dopFileRapprochementsDlq()).to(dopEvenementsLettresMortes()).with(FILE_DLQ);
    }

    /** Pas de nouvel essai pour un refus définitif : le message part directement en DLQ. */
    @Bean
    RabbitRetryTemplateCustomizer refusDefinitifSansNouvelEssai(RabbitProperties rabbit) {
        return (cible, modele) -> {
            if (cible == RabbitRetryTemplateCustomizer.Target.LISTENER)
                modele.setRetryPolicy(new SimpleRetryPolicy(rabbit.getListener().getSimple().getRetry().getMaxAttempts(),
                    Map.of(AmqpRejectAndDontRequeueException.class, false), true, true));
        };
    }
}
