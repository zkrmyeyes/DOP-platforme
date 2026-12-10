package ma.ensa.dop.notification.service;

import ma.ensa.dop.notification.amqp.DepotDeclaration;
import ma.ensa.dop.notification.amqp.MiseEnDemeure;
import ma.ensa.dop.notification.amqp.ObservationEmise;
import ma.ensa.dop.notification.courriel.EnvoiCourriel;
import ma.ensa.dop.notification.dto.NotificationResponse;
import ma.ensa.dop.notification.entity.Notification;
import ma.ensa.dop.notification.entity.TypeNotification;
import ma.ensa.dop.notification.repository.NotificationRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;

/**
 * S38 (confirmation de dépôt), S71 (observation, mise en demeure) et centre de notifications (S49).
 * Chaque notification est aussi envoyée par courriel (journalisé seulement si le SMTP est désactivé).
 */
@Service
public class NotificationService {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.FRANCE);
    private static final DateTimeFormatter DATE_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm", Locale.FRANCE);
    public static final int LIMITE_MAX = 100;

    private final NotificationRepository depot;
    private final EnvoiCourriel courriel;
    private final Clock clock;

    private final String urlFrontend;

    public NotificationService(NotificationRepository depot, EnvoiCourriel courriel, Clock clock,
                               @org.springframework.beans.factory.annotation.Value("${dop.notification.url-frontend:http://localhost:3000}")
                               String urlFrontend) {
        this.depot = depot;
        this.courriel = courriel;
        this.clock = clock;
        this.urlFrontend = urlFrontend.replaceAll("/+$", "");
    }

    // ---------- réception des annonces ----------

    @Transactional
    public void depotConfirme(DepotDeclaration d) {
        String quand = DATE_HEURE.format(d.soumiseLe().atZone(clock.getZone()));
        creer("depot:" + d.declarationId(), d.declarantEmail(), TypeNotification.DEPOT_CONFIRME,
            "Déclaration déposée",
            "Votre déclaration n° %s a bien été déposée le %s. Le récépissé est disponible dans votre espace."
                .formatted(d.numeroDepot(), quand),
            "/declarations/" + d.declarationId());
    }

    @Transactional
    public void observation(ObservationEmise o) {
        creer("observation:" + o.observationId(), o.declarantEmail(), TypeNotification.OBSERVATION,
            "Observation sur votre déclaration",
            ("Un magistrat a émis une observation sur votre déclaration n° %s. Vous disposez de %d jours pour y "
                + "répondre, jusqu'au %s. Consultez-la et répondez depuis votre espace.")
                .formatted(o.numeroDepot(), o.delaiJours(), DATE.format(o.echeance())),
            "/espace-declarant");
    }

    @Transactional
    public void miseEnDemeure(MiseEnDemeure m) {
        LocalDate le = m.miseEnDemeureLe().atZone(clock.getZone()).toLocalDate();
        long delai = ChronoUnit.DAYS.between(le, m.echeanceRegularisation());
        creer("mise-en-demeure:" + m.observationId(), m.declarantEmail(), TypeNotification.MISE_EN_DEMEURE,
            "Mise en demeure",
            ("L'observation sur votre déclaration n° %s est restée sans réponse à son échéance du %s. Vous êtes mis "
                + "en demeure de régulariser dans un délai de %d jours, jusqu'au %s. Passé ce délai, le dossier peut "
                + "être transmis au ministère public.")
                .formatted(m.numeroDepot(), DATE.format(m.echeanceObservation()), delai,
                    DATE.format(m.echeanceRegularisation())),
            "/espace-declarant");
    }

    /**
     * S68 - Lien « mot de passe oublié » : courriel seulement (l'utilisateur ne peut pas se connecter pour lire une
     * notification). Le jeton est placé après « # » : il n'est jamais envoyé au serveur ni écrit dans ses journaux.
     */
    public void lienReinitialisation(ma.ensa.dop.notification.amqp.LienReinitialisation l) {
        String lien = urlFrontend + "/#/reinitialisation?jeton=" + l.jeton();
        courriel.envoyer(l.email().trim().toLowerCase(Locale.ROOT), "Réinitialisation de votre mot de passe",
            ("Vous avez demandé à changer votre mot de passe. Ouvrez ce lien avant le %s pour en choisir un nouveau "
                + "(il ne sert qu'une fois) :%n%s%n%nSi vous n'êtes pas à l'origine de cette demande, ignorez ce "
                + "message : votre mot de passe actuel reste valable.")
                .formatted(DATE_HEURE.format(l.expireLe().atZone(clock.getZone())), lien));
    }

    private void creer(String cle, String destinataire, TypeNotification type, String titre, String message, String lien) {
        if (depot.existsByCle(cle)) return;            // annonce reçue deux fois
        try {
            depot.saveAndFlush(new Notification(cle, destinataire, type, titre, message, lien, clock.instant()));
        } catch (DataIntegrityViolationException doublonConcurrent) {
            return;
        }
        courriel.envoyer(destinataire, titre, message);
    }

    // ---------- centre de notifications ----------

    @Transactional(readOnly = true)
    public List<NotificationResponse> lister(String destinataire, int limite) {
        int taille = Math.min(Math.max(limite, 1), LIMITE_MAX);
        return depot.findByDestinataireOrderByCreeLeDescIdDesc(normaliser(destinataire), PageRequest.of(0, taille))
            .stream().map(NotificationResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public long nonLues(String destinataire) {
        return depot.countByDestinataireAndLueLeIsNull(normaliser(destinataire));
    }

    /** 404 si la notification n'existe pas ou appartient à quelqu'un d'autre : on ne révèle pas son existence. */
    @Transactional
    public void marquerLue(Long id, String destinataire) {
        depot.findByIdAndDestinataire(id, normaliser(destinataire))
            .orElseThrow(() -> new NoSuchElementException("Notification introuvable"))
            .marquerLue(clock.instant());
    }

    @Transactional
    public int marquerToutesLues(String destinataire) {
        return depot.marquerToutesLues(normaliser(destinataire), clock.instant());
    }

    private static String normaliser(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
