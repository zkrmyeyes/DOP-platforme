package ma.ensa.dop.commons.evenements;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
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

    /** Consommateurs : lecture et contrôle des annonces reçues (refus vers la DLQ si illisibles ou invalides). */
    @Bean
    LecteurAnnonces lecteurAnnonces(ObjectMapper json, Validator validateur) {
        return new LecteurAnnonces(json, validateur);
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

    /** S24 - Récépissés : chaque déclaration déposée, avec sa file de lettres mortes. */
    @Bean
    Declarables dopFileRecepisses() {
        return fileAvecLettresMortes(TopologieAmqp.FILE_RECEPISSES, TopologieAmqp.FILE_RECEPISSES_DLQ,
            TopologieAmqp.CLE_DECLARATION_SOUMISE);
    }

    /** S25 - Dossiers de suivi : chaque déclaration déposée, avec sa file de lettres mortes. */
    @Bean
    Declarables dopFileDossiers() {
        return fileAvecLettresMortes(TopologieAmqp.FILE_DOSSIERS, TopologieAmqp.FILE_DOSSIERS_DLQ,
            TopologieAmqp.CLE_DECLARATION_SOUMISE);
    }

    /** S47 - Conformité des assujettis : chaque déclaration déposée, avec sa file de lettres mortes. */
    @Bean
    Declarables dopFileConformite() {
        return fileAvecLettresMortes(TopologieAmqp.FILE_CONFORMITE, TopologieAmqp.FILE_CONFORMITE_DLQ,
            TopologieAmqp.CLE_DECLARATION_SOUMISE);
    }

    /** S38 - Notifications : confirmation de chaque dépôt au déclarant. */
    @Bean
    Declarables dopFileNotificationsDepots() {
        return fileAvecLettresMortes(TopologieAmqp.FILE_NOTIF_DEPOTS, TopologieAmqp.FILE_NOTIF_DEPOTS_DLQ,
            TopologieAmqp.CLE_DECLARATION_SOUMISE);
    }

    /** S71 - Notifications : observation émise par un magistrat (délai de réponse). */
    @Bean
    Declarables dopFileNotificationsObservations() {
        return fileAvecLettresMortes(TopologieAmqp.FILE_NOTIF_OBSERVATIONS, TopologieAmqp.FILE_NOTIF_OBSERVATIONS_DLQ,
            TopologieAmqp.CLE_OBSERVATION_EMISE);
    }

    /** S71 - Notifications : mise en demeure (délai de régularisation). */
    @Bean
    Declarables dopFileNotificationsMisesEnDemeure() {
        return fileAvecLettresMortes(TopologieAmqp.FILE_NOTIF_MISES_EN_DEMEURE,
            TopologieAmqp.FILE_NOTIF_MISES_EN_DEMEURE_DLQ, TopologieAmqp.CLE_MISE_EN_DEMEURE);
    }

    /** S74 - Tableau de bord de conformité : chaque mise en demeure, avec sa file de lettres mortes. */
    @Bean
    Declarables dopFileTableauMisesEnDemeure() {
        return fileAvecLettresMortes(TopologieAmqp.FILE_TABLEAU_MISES_EN_DEMEURE,
            TopologieAmqp.FILE_TABLEAU_MISES_EN_DEMEURE_DLQ, TopologieAmqp.CLE_MISE_EN_DEMEURE);
    }

    /** S68 - Notifications : courriel du lien de réinitialisation du mot de passe. */
    @Bean
    Declarables dopFileNotificationsReinitialisations() {
        return fileAvecLettresMortes(TopologieAmqp.FILE_NOTIF_REINITIALISATIONS,
            TopologieAmqp.FILE_NOTIF_REINITIALISATIONS_DLQ, TopologieAmqp.CLE_REINITIALISATION);
    }

    /** S37 - Notifications : rappel avant une échéance du déclarant, quel que soit le service qui la suit. */
    @Bean
    Declarables dopFileNotificationsRappels() {
        return fileAvecLettresMortes(TopologieAmqp.FILE_NOTIF_RAPPELS, TopologieAmqp.FILE_NOTIF_RAPPELS_DLQ,
            TopologieAmqp.CLE_RAPPEL_ECHEANCE);
    }

    /** S31 - Rapprochement avec les administrations : chaque déclaration déposée, avec sa file de lettres mortes. */
    @Bean
    Declarables dopFileRapprochements() {
        return fileAvecLettresMortes(TopologieAmqp.FILE_RAPPROCHEMENTS, TopologieAmqp.FILE_RAPPROCHEMENTS_DLQ,
            TopologieAmqp.CLE_DECLARATION_SOUMISE);
    }

    /** S32 - Notifications : écarts détectés, à examiner par les magistrats du ressort. */
    @Bean
    Declarables dopFileNotificationsEcarts() {
        return fileAvecLettresMortes(TopologieAmqp.FILE_NOTIF_ECARTS, TopologieAmqp.FILE_NOTIF_ECARTS_DLQ,
            TopologieAmqp.CLE_ECARTS_DETECTES);
    }

    /** Une file durable liée à l'échange commun, et sa DLQ liée à l'échange des lettres mortes. */
    static Declarables fileAvecLettresMortes(String file, String dlq, String cleRoutage) {
        Queue principale = QueueBuilder.durable(file)
            .deadLetterExchange(TopologieAmqp.ECHANGE_LETTRES_MORTES)
            .deadLetterRoutingKey(dlq)
            .build();
        Queue lettresMortes = QueueBuilder.durable(dlq).build();
        return new Declarables(principale, lettresMortes,
            new Binding(file, Binding.DestinationType.QUEUE, TopologieAmqp.ECHANGE, cleRoutage, null),
            new Binding(dlq, Binding.DestinationType.QUEUE, TopologieAmqp.ECHANGE_LETTRES_MORTES, dlq, null));
    }
}
