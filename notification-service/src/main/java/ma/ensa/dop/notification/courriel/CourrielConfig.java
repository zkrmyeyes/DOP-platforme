package ma.ensa.dop.notification.courriel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Démonstrateur : par défaut, aucun courriel ne part ; l'envoi est seulement journalisé (adresse masquée).
 * Avec dop.notification.smtp.actif=true et spring.mail.host (ex. un serveur SMTP de test comme Mailpit),
 * les courriels partent réellement. Un échec d'envoi n'empêche jamais la notification dans l'application.
 */
@Configuration
public class CourrielConfig {
    private static final Logger LOG = LoggerFactory.getLogger(CourrielConfig.class);

    @Bean
    EnvoiCourriel envoiCourriel(@Value("${dop.notification.smtp.actif:false}") boolean smtpActif,
                                @Value("${dop.notification.smtp.expediteur:no-reply@dop.local}") String expediteur,
                                ObjectProvider<JavaMailSender> mail) {
        JavaMailSender sender = smtpActif ? mail.getIfAvailable() : null;
        if (sender == null) {
            return (destinataire, sujet, texte) ->
                LOG.info("Courriel non envoyé (SMTP désactivé) : « {} » pour {}", sujet, EnvoiCourriel.masquer(destinataire));
        }
        return (destinataire, sujet, texte) -> {
            SimpleMailMessage m = new SimpleMailMessage();
            m.setFrom(expediteur);
            m.setTo(destinataire);
            m.setSubject("[DOP - démonstrateur] " + sujet);
            m.setText(texte + "\n\nDémonstrateur académique : données fictives uniquement.");
            try {
                sender.send(m);
            } catch (RuntimeException e) {
                LOG.warn("Échec d'envoi du courriel « {} » pour {} : {}", sujet, EnvoiCourriel.masquer(destinataire),
                    e.getClass().getSimpleName());
            }
        };
    }
}
