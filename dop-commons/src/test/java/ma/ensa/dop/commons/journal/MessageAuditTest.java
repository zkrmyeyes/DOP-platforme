package ma.ensa.dop.commons.journal;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class MessageAuditTest {

    @Test void a_system_action_has_the_system_actor_and_no_role_nor_ip() {
        Instant quand = Instant.parse("2027-02-09T01:00:00Z");
        MessageAudit m = MessageAudit.systeme("workflow-service", "MISE_EN_DEMEURE", "/dossiers/7", quand, "observation=3");

        assertThat(m.service()).isEqualTo("workflow-service");
        assertThat(m.actor()).isEqualTo("systeme");
        assertThat(m.actorRole()).isNull();
        assertThat(m.sourceIp()).isNull();
        assertThat(m.action()).isEqualTo("MISE_EN_DEMEURE");
        assertThat(m.resource()).isEqualTo("/dossiers/7");
        assertThat(m.occurredAt()).isEqualTo(quand);
        assertThat(m.details()).isEqualTo("observation=3");
        // Contrat audit-service : résultat sur 10 caractères au plus.
        assertThat(m.outcome()).isEqualTo("SUCCES").hasSizeLessThanOrEqualTo(10);
    }
}
