package ma.ensa.dop.notification.service;

import ma.ensa.dop.commons.evenements.RappelEcheance;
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
 * S38 (confirmation de dépôt), S71 (observation, mise en demeure), S37 (rappels avant échéance) et centre de
 * notifications (S49).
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
     * S37 - Rappel avant une échéance : un seul par référence (annonce reçue deux fois : ignorée). Les jours restants
     * sont comptés depuis la date du rappel, pas depuis sa réception (un rappel resté en file garde son texte).
     */
    @Transactional
    public void rappel(RappelEcheance r) {
        LocalDate le = r.emisLe().atZone(clock.getZone()).toLocalDate();
        String date = DATE.format(r.echeance()) + " (" + delaiRestant(ChronoUnit.DAYS.between(le, r.echeance())) + ")";
        String titre;
        String message;
        String lien = "/espace-declarant";
        switch (r.nature()) {
            case DECLARATION_INITIALE -> {
                titre = "Rappel : déclaration de patrimoine à déposer";
                message = ("Votre déclaration de patrimoine initiale doit être déposée au plus tard le %s. Passé cette "
                    + "date, vous serez en défaut de déclaration. Préparez-la et déposez-la depuis votre espace.")
                    .formatted(date);
                lien = "/declarations";
            }
            case DECLARATION_CESSATION -> {
                titre = "Rappel : déclaration de cessation à déposer";
                message = ("Votre déclaration de cessation de fonctions doit être déposée au plus tard le %s. Votre "
                    + "brouillon est enregistré : complétez-le et déposez-le depuis votre espace.").formatted(date);
                lien = r.declarationId() == null ? "/declarations" : "/declarations/" + r.declarationId();
            }
            case REPONSE_OBSERVATION -> {
                titre = "Rappel : observation en attente de réponse";
                message = ("L'observation sur %s attend votre réponse au plus tard le %s. Sans réponse à cette date, "
                    + "vous serez mis en demeure. Répondez depuis votre espace.").formatted(declaration(r), date);
            }
            case REGULARISATION -> {
                titre = "Rappel : mise en demeure à régulariser";
                message = ("La mise en demeure concernant %s doit être régularisée au plus tard le %s, en répondant à "
                    + "l'observation. Passé cette date, le dossier peut être transmis au ministère public.")
                    .formatted(declaration(r), date);
            }
            default -> throw new IllegalStateException("Nature d'échéance inconnue : " + r.nature());
        }
        creer("rappel:" + r.reference(), r.destinataire(), TypeNotification.RAPPEL_ECHEANCE, titre, message, lien);
    }

    private static String delaiRestant(long jours) {
        if (jours <= 0) return "aujourd'hui";
        if (jours == 1) return "demain";
        return "dans " + jours + " jours";
    }

    private static String declaration(RappelEcheance r) {
        return r.numeroDepot() == null ? "votre déclaration" : "votre déclaration n° " + r.numeroDepot();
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
