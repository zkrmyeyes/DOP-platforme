package ma.ensa.dop.commons.evenements;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;

import static org.assertj.core.api.Assertions.assertThat;

/** S24 - File des récépissés : durable, liée aux dépôts, avec sa file de lettres mortes. */
class TopologieAmqpTest {

    @Test void the_receipt_queue_receives_deposits_and_dead_letters_go_to_its_dlq() {
        Declarables d = new EvenementsAutoConfiguration().dopFileRecepisses();

        Queue file = d.getDeclarablesByType(Queue.class).stream()
            .filter(q -> q.getName().equals("dop.document.recepisses")).findFirst().orElseThrow();
        assertThat(file.isDurable()).isTrue();
        assertThat(file.getArguments())
            .containsEntry("x-dead-letter-exchange", "dop.evenements.dlx")
            .containsEntry("x-dead-letter-routing-key", "dop.document.recepisses.dlq");
        assertThat(d.getDeclarablesByType(Queue.class)).extracting(Queue::getName).contains("dop.document.recepisses.dlq");

        assertThat(d.getDeclarablesByType(Binding.class))
            .anySatisfy(b -> {
                assertThat(b.getDestination()).isEqualTo("dop.document.recepisses");
                assertThat(b.getExchange()).isEqualTo("dop.evenements");
                assertThat(b.getRoutingKey()).isEqualTo("declaration.soumise");
            })
            .anySatisfy(b -> {
                assertThat(b.getDestination()).isEqualTo("dop.document.recepisses.dlq");
                assertThat(b.getExchange()).isEqualTo("dop.evenements.dlx");
            });
    }
}
