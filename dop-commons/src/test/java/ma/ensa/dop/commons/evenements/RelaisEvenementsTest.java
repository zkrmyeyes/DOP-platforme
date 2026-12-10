package ma.ensa.dop.commons.evenements;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitOperations;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RelaisEvenementsTest {
    private final EvenementSortantRepository depot = mock(EvenementSortantRepository.class);
    private final RabbitOperations rabbit = mock(RabbitOperations.class);
    private final RabbitOperations canal = mock(RabbitOperations.class);
    private final RelaisEvenements relais = new RelaisEvenements(depot, rabbit, "declaration-service");

    private static EvenementSortant evenement(String id) {
        return new EvenementSortant(id, "audit.declaration-service", "{\"action\":\"CONSULTATION\"}", Instant.now());
    }

    @Test void a_confirmed_event_is_sent_then_removed_from_the_outbox() {
        EvenementSortant e = evenement("11111111-1111-1111-1111-111111111111");
        when(depot.findTop100ByOrderByIdAsc()).thenReturn(List.of(e));
        when(rabbit.invoke(any())).thenAnswer(inv -> ((RabbitOperations.OperationsCallback<?>) inv.getArgument(0)).doInRabbit(canal));

        relais.relayer();

        ArgumentCaptor<Message> envoye = ArgumentCaptor.forClass(Message.class);
        verify(canal).send(eq(TopologieAmqp.ECHANGE), eq("audit.declaration-service"), envoye.capture());
        verify(canal).waitForConfirmsOrDie(5_000);
        Message m = envoye.getValue();
        assertThat(m.getMessageProperties().getMessageId()).isEqualTo(e.getEvenementId());
        assertThat(m.getMessageProperties().getContentType()).isEqualTo("application/json");
        assertThat(m.getMessageProperties().getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
        assertThat(new String(m.getBody(), StandardCharsets.UTF_8)).isEqualTo("{\"action\":\"CONSULTATION\"}");
        verify(depot).delete(e);
    }

    @Test void when_the_broker_is_down_events_stay_in_the_outbox_in_order() {
        EvenementSortant premier = evenement("22222222-2222-2222-2222-222222222222");
        EvenementSortant second = evenement("33333333-3333-3333-3333-333333333333");
        when(depot.findTop100ByOrderByIdAsc()).thenReturn(List.of(premier, second));
        when(rabbit.invoke(any())).thenThrow(new AmqpConnectException(new ConnectException("Connection refused")));

        relais.relayer();

        assertThat(premier.getTentatives()).isEqualTo(1);
        assertThat(premier.getDerniereErreur()).contains("Connection refused");
        verify(depot).save(premier);
        verify(depot, never()).delete(any());
        assertThat(second.getTentatives()).isZero();       // on s'arrête au premier échec : l'ordre est conservé
    }
}
