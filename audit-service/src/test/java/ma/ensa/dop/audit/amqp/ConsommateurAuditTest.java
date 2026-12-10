package ma.ensa.dop.audit.amqp;

import ma.ensa.dop.audit.entity.AuditEvent;
import ma.ensa.dop.audit.repository.AuditEventRepository;
import ma.ensa.dop.audit.service.AuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** S62 / S67 - Réception des entrées de journal publiées par les services via RabbitMQ. */
@SpringBootTest(properties = "dop.jwt.secret=test-only-secret-0123456789-abcdefghij")
class ConsommateurAuditTest {
    private static final String ENTREE = """
        {"service":"declaration-service","actor":"sara@test.ma","actorRole":"DECLARANT","action":"CONSULTATION",
         "resource":"/declarations/42","outcome":"200","sourceIp":"203.0.113.7",
         "occurredAt":"2026-12-10T09:15:30.123Z","details":"GET /declarations/{id}"}""";

    @Autowired ConsommateurAudit consommateur;
    @Autowired AuditService service;
    @Autowired AuditEventRepository depot;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void vider() { jdbc.update("delete from audit_event"); }

    private static Message message(String id, String json) {
        MessageProperties p = new MessageProperties();
        p.setMessageId(id);
        p.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        return new Message(json.getBytes(StandardCharsets.UTF_8), p);
    }

    private List<AuditEvent> journal() { return depot.findAllByOrderBySeqNoAsc(); }

    @Test void an_access_published_by_a_service_is_chained_with_its_whole_context() {
        consommateur.recevoir(message("11111111-1111-1111-1111-111111111111", ENTREE));

        AuditEvent e = journal().get(0);
        assertThat(e.getActor()).isEqualTo("sara@test.ma");
        assertThat(e.getActorRole()).isEqualTo("DECLARANT");
        assertThat(e.getAction()).isEqualTo("CONSULTATION");
        assertThat(e.getResource()).isEqualTo("/declarations/42");
        assertThat(e.getOutcome()).isEqualTo("200");
        assertThat(e.getSourceIp()).isEqualTo("203.0.113.7");
        assertThat(e.getService()).isEqualTo("declaration-service");
        assertThat(e.getOccurredAt()).isEqualTo(Instant.parse("2026-12-10T09:15:30.123Z"));
        assertThat(service.verify().valid()).isTrue();
    }

    @Test void the_same_message_received_twice_is_journaled_once() {
        consommateur.recevoir(message("22222222-2222-2222-2222-222222222222", ENTREE));
        consommateur.recevoir(message("22222222-2222-2222-2222-222222222222", ENTREE));
        assertThat(journal()).hasSize(1);
    }

    @Test void an_unreadable_message_goes_to_the_dead_letter_queue() {
        assertThatThrownBy(() -> consommateur.recevoir(message("33333333-3333-3333-3333-333333333333", "pas du json")))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        assertThat(journal()).isEmpty();
    }

    @Test void an_invalid_message_goes_to_the_dead_letter_queue() {
        String sansActeur = ENTREE.replace("\"actor\":\"sara@test.ma\",", "");
        assertThatThrownBy(() -> consommateur.recevoir(message("44444444-4444-4444-4444-444444444444", sansActeur)))
            .isInstanceOf(AmqpRejectAndDontRequeueException.class)
            .hasMessageContaining("actor");
        assertThat(journal()).isEmpty();
    }

    @Test void a_tampered_context_breaks_the_chain() {
        consommateur.recevoir(message("55555555-5555-5555-5555-555555555555", ENTREE));
        jdbc.update("update audit_event set source_ip = '198.51.100.1'");
        assertThat(service.verify().valid()).isFalse();
    }
}
