package ma.ensa.dop.notification.courriel;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EnvoiCourrielTest {

    @SuppressWarnings("unchecked")
    private static ObjectProvider<JavaMailSender> fournisseur(JavaMailSender sender) {
        ObjectProvider<JavaMailSender> p = mock(ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(sender);
        return p;
    }

    @Test void addresses_are_masked_in_logs() {
        assertThat(EnvoiCourriel.masquer("sara@test.ma")).isEqualTo("s***@test.ma");
        assertThat(EnvoiCourriel.masquer("invalide")).isEqualTo("***");
    }

    @Test void smtp_disabled_sends_nothing() {
        JavaMailSender sender = mock(JavaMailSender.class);
        new CourrielConfig().envoiCourriel(false, "no-reply@dop.local", fournisseur(sender)).envoyer("sara@test.ma", "Sujet", "Texte");
        verify(sender, never()).send(any(SimpleMailMessage.class));
    }

    @Test void smtp_enabled_sends_and_a_failure_never_propagates() {
        JavaMailSender sender = mock(JavaMailSender.class);
        EnvoiCourriel envoi = new CourrielConfig().envoiCourriel(true, "no-reply@dop.local", fournisseur(sender));
        envoi.envoyer("sara@test.ma", "Sujet", "Texte");
        verify(sender).send(any(SimpleMailMessage.class));

        doThrow(new MailSendException("SMTP indisponible")).when(sender).send(any(SimpleMailMessage.class));
        assertThatCode(() -> envoi.envoyer("sara@test.ma", "Sujet", "Texte")).doesNotThrowAnyException();
    }
}
