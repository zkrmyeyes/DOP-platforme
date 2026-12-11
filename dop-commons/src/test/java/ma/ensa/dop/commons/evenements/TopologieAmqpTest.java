package ma.ensa.dop.commons.evenements;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;

import static org.assertj.core.api.Assertions.assertThat;

/** Files des consommateurs : durables, liées à leur clé de routage, avec leur file de lettres mortes. */
class TopologieAmqpTest {

    @Test void the_receipt_queue_receives_deposits_and_dead_letters_go_to_its_dlq() {
        verifier(new EvenementsAutoConfiguration().dopFileRecepisses(), "dop.document.recepisses", "declaration.soumise");
    }

    @Test void the_case_file_queue_receives_deposits_too() {
        verifier(new EvenementsAutoConfiguration().dopFileDossiers(), "dop.workflow.dossiers", "declaration.soumise");
    }

    @Test void notification_queues_receive_deposits_observations_and_formal_notices() {
        EvenementsAutoConfiguration conf = new EvenementsAutoConfiguration();
        verifier(conf.dopFileNotificationsDepots(), "dop.notification.depots", "declaration.soumise");
        verifier(conf.dopFileNotificationsObservations(), "dop.notification.observations", "dossier.observation.emise");
        verifier(conf.dopFileNotificationsMisesEnDemeure(), "dop.notification.mises-en-demeure", "dossier.mise-en-demeure");
        verifier(conf.dopFileNotificationsReinitialisations(), "dop.notification.reinitialisations",
            "compte.reinitialisation.demandee");
        verifier(conf.dopFileNotificationsRappels(), "dop.notification.rappels", "echeance.rappel");
    }

    @Test void reconciliation_receives_deposits_and_magistrates_are_notified_of_discrepancies() {
        EvenementsAutoConfiguration conf = new EvenementsAutoConfiguration();
        verifier(conf.dopFileRapprochements(), "dop.reconciliation.depots", "declaration.soumise");
        verifier(conf.dopFileNotificationsEcarts(), "dop.notification.ecarts", "rapprochement.ecarts-detectes");
    }

    @Test void the_dashboard_queue_receives_formal_notices() {
        verifier(new EvenementsAutoConfiguration().dopFileTableauMisesEnDemeure(), "dop.assujettis.mises-en-demeure",
            "dossier.mise-en-demeure");
    }

    private static void verifier(Declarables d, String nom, String cle) {
        Queue file = d.getDeclarablesByType(Queue.class).stream()
            .filter(q -> q.getName().equals(nom)).findFirst().orElseThrow();
        assertThat(file.isDurable()).isTrue();
        assertThat(file.getArguments())
            .containsEntry("x-dead-letter-exchange", "dop.evenements.dlx")
            .containsEntry("x-dead-letter-routing-key", nom + ".dlq");
        assertThat(d.getDeclarablesByType(Queue.class)).extracting(Queue::getName).contains(nom + ".dlq");

        assertThat(d.getDeclarablesByType(Binding.class))
            .anySatisfy(b -> {
                assertThat(b.getDestination()).isEqualTo(nom);
                assertThat(b.getExchange()).isEqualTo("dop.evenements");
                assertThat(b.getRoutingKey()).isEqualTo(cle);
            })
            .anySatisfy(b -> {
                assertThat(b.getDestination()).isEqualTo(nom + ".dlq");
                assertThat(b.getExchange()).isEqualTo("dop.evenements.dlx");
            });
    }
}
