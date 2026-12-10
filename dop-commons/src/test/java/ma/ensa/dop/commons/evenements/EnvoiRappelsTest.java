package ma.ensa.dop.commons.evenements;

import ma.ensa.dop.commons.journal.MessageAudit;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EnvoiRappelsTest {
    // Fuseau du service à UTC+1 : à 23 h 30 UTC le 10 décembre, il est déjà 0 h 30 le 11 décembre.
    private static final ZoneOffset FUSEAU = ZoneOffset.ofHours(1);
    private static final Instant MINUIT_PASSE = Instant.parse("2026-12-10T23:30:00Z");

    private final PublicateurEvenements publicateur = mock(PublicateurEvenements.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final EnvoiRappels envoi = new EnvoiRappels(publicateur, transactions, Clock.fixed(MINUIT_PASSE, FUSEAU),
        "declaration-service");

    EnvoiRappelsTest() {
        when(transactions.getTransaction(any())).thenAnswer(inv -> new SimpleTransactionStatus());
    }

    @Test void the_window_runs_from_today_in_the_service_time_zone_to_the_delay_both_included() {
        EnvoiRappels.Fenetre fenetre = envoi.fenetre(15);

        assertThat(fenetre.debut()).isEqualTo(LocalDate.of(2026, 12, 11));
        assertThat(fenetre.fin()).isEqualTo(LocalDate.of(2026, 12, 26));
        assertThat(fenetre.contient(LocalDate.of(2026, 12, 11))).isTrue();
        assertThat(fenetre.contient(LocalDate.of(2026, 12, 26))).isTrue();
        assertThat(fenetre.contient(LocalDate.of(2026, 12, 10))).as("échéance passée").isFalse();
        assertThat(fenetre.contient(LocalDate.of(2026, 12, 27))).as("trop tôt pour un rappel").isFalse();
        assertThat(fenetre.contient(null)).as("pas d'échéance").isFalse();
        assertThat(envoi.maintenant()).isEqualTo(MINUIT_PASSE);
    }

    @Test void each_item_gets_its_own_transaction_and_only_sent_reminders_are_counted() {
        int envoyes = envoi.pourChacun(List.of(1L, 2L, 3L), id -> id != 2);

        assertThat(envoyes).isEqualTo(2);
        verify(transactions, times(3)).getTransaction(any());
        verify(transactions, times(3)).commit(any());
    }

    @Test void a_failing_item_is_rolled_back_without_stopping_the_others() {
        int envoyes = envoi.pourChacun(List.of(1L, 2L, 3L), id -> {
            if (id == 2) throw new IllegalStateException("base momentanément indisponible");
            return true;
        });

        assertThat(envoyes).isEqualTo(2);
        verify(transactions, times(2)).commit(any());
        verify(transactions).rollback(any(TransactionStatus.class));
    }

    @Test void the_reminder_and_its_audit_entry_are_published_together() {
        RappelEcheance rappel = RappelEcheance.cessation(7, "sara@test.ma", LocalDate.of(2026, 12, 20), MINUIT_PASSE);

        envoi.publier(rappel, "/declarations/7", "declaration de cessation, echeance=2026-12-20");

        verify(publicateur).publier(TopologieAmqp.CLE_RAPPEL_ECHEANCE, rappel);
        ArgumentCaptor<Object> audit = ArgumentCaptor.forClass(Object.class);
        verify(publicateur).publier(eq("audit.declaration-service"), audit.capture());
        assertThat(audit.getValue()).isEqualTo(new MessageAudit("declaration-service", MessageAudit.SYSTEME, null,
            EnvoiRappels.ACTION, "/declarations/7", MessageAudit.SUCCES, null, MINUIT_PASSE,
            "declaration de cessation, echeance=2026-12-20"));
    }
}
