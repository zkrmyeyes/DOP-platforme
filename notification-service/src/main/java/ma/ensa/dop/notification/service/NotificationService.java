package ma.ensa.dop.notification.service;

import ma.ensa.dop.commons.evenements.RappelEcheance;
import ma.ensa.dop.notification.amqp.DepotDeclaration;
import ma.ensa.dop.notification.amqp.EcartsDetectes;
import ma.ensa.dop.notification.amqp.MiseEnDemeure;
import ma.ensa.dop.notification.amqp.ObservationEmise;
import ma.ensa.dop.notification.courriel.EnvoiCourriel;
import ma.ensa.dop.notification.dto.NotificationResponse;
import ma.ensa.dop.notification.entity.Notification;
import ma.ensa.dop.notification.entity.NotificationRessort;
import ma.ensa.dop.notification.entity.TypeNotification;
import ma.ensa.dop.notification.repository.NotificationRepository;
import ma.ensa.dop.notification.repository.NotificationRessortRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * S38 (confirmation de dépôt), S71 (observation, mise en demeure), S37 (rappels avant échéance), S32 (écarts détectés,
 * pour les magistrats du ressort) et centre de notifications (S49).
 * Chaque notification personnelle est aussi envoyée par courriel (journalisé seulement si le SMTP est désactivé) ;
 * une notification de ressort reste dans l'application (les adresses des magistrats ne sont pas connues ici).
 */
@Service
public class NotificationService {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.FRANCE);
    private static final DateTimeFormatter DATE_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm", Locale.FRANCE);
    public static final int LIMITE_MAX = 100;
    private static final String PREFIXE_COPIE = "ressort:";
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository depot;
    private final NotificationRessortRepository ressorts;
    private final EnvoiCourriel courriel;
    private final TransactionTemplate nouvelleTransaction;
    private final Clock clock;

    private final String urlFrontend;

    public NotificationService(NotificationRepository depot, NotificationRessortRepository ressorts,
                               EnvoiCourriel courriel, PlatformTransactionManager transactions, Clock clock,
                               @org.springframework.beans.factory.annotation.Value("${dop.notification.url-frontend:http://localhost:3000}")
                               String urlFrontend) {
        this.depot = depot;
        this.ressorts = ressorts;
        this.courriel = courriel;
        this.nouvelleTransaction = new TransactionTemplate(transactions);
        this.nouvelleTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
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
        Rappel texte = switch (r.nature()) {
            case DECLARATION_INITIALE -> new Rappel("Rappel : déclaration de patrimoine à déposer",
                ("Votre déclaration de patrimoine initiale doit être déposée au plus tard le %s. Passé cette date, vous "
                    + "serez en défaut de déclaration. Préparez-la et déposez-la depuis votre espace.").formatted(date),
                "/declarations");
            case DECLARATION_CESSATION -> new Rappel("Rappel : déclaration de cessation à déposer",
                ("Votre déclaration de cessation de fonctions doit être déposée au plus tard le %s. Votre brouillon est "
                    + "enregistré : complétez-le et déposez-le depuis votre espace.").formatted(date),
                r.declarationId() == null ? "/declarations" : "/declarations/" + r.declarationId());
            case REPONSE_OBSERVATION -> new Rappel("Rappel : observation en attente de réponse",
                ("L'observation sur %s attend votre réponse au plus tard le %s. Sans réponse à cette date, vous serez "
                    + "mis en demeure. Répondez depuis votre espace.").formatted(declaration(r), date),
                "/espace-declarant");
            case REGULARISATION -> new Rappel("Rappel : mise en demeure à régulariser",
                ("La mise en demeure concernant %s doit être régularisée au plus tard le %s, en répondant à "
                    + "l'observation. Passé cette date, le dossier peut être transmis au ministère public.")
                    .formatted(declaration(r), date),
                "/espace-declarant");
        };
        creer("rappel:" + r.reference(), r.destinataire(), TypeNotification.RAPPEL_ECHEANCE, texte.titre(),
            texte.message(), texte.lien());
    }

    /**
     * S32 - Écarts détectés par le rapprochement d'une déclaration avec les administrations : une notification pour
     * tous les magistrats du ressort du dossier (une seule par dossier, même si l'annonce arrive deux fois).
     */
    @Transactional
    public void ecartsDetectes(EcartsDetectes e) {
        String cle = "ecarts:" + e.dossierId();
        if (ressorts.existsByCle(cle)) return;           // annonce reçue deux fois
        String quand = DATE_HEURE.format(e.detectesLe().atZone(clock.getZone()));
        String nombre = e.nombreEcarts() == 1 ? "1 écart" : e.nombreEcarts() + " écarts";
        try {
            ressorts.saveAndFlush(new NotificationRessort(cle, e.ressort(), TypeNotification.ECARTS_DETECTES,
                "Écarts détectés sur un dossier",
                ("Le rapprochement de la déclaration n° %s avec les administrations a détecté %s le %s. Consultez le "
                    + "détail dans le dossier et qualifiez chaque écart : faux positif ou confirmé.")
                    .formatted(e.numeroDepot(), nombre, quand),
                "/dossiers/" + e.dossierId(), clock.instant()));
        } catch (DataIntegrityViolationException doublonConcurrent) {
            log.debug("Écarts du dossier {} déjà annoncés", e.dossierId());
        }
    }

    /** Texte d'un rappel : titre, message et page où agir. */
    private record Rappel(String titre, String message, String lien) { }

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

    public List<NotificationResponse> lister(Destinataire d, int limite) {
        copierNotificationsDuRessort(d);
        int taille = Math.min(Math.max(limite, 1), LIMITE_MAX);
        return depot.findByDestinataireOrderByCreeLeDescIdDesc(d.email(), PageRequest.of(0, taille))
            .stream().map(NotificationResponse::from).toList();
    }

    public long nonLues(Destinataire d) {
        copierNotificationsDuRessort(d);
        return depot.countByDestinataireAndLueLeIsNull(d.email());
    }

    /** 404 si la notification n'existe pas ou appartient à quelqu'un d'autre : on ne révèle pas son existence. */
    @Transactional
    public void marquerLue(Long id, String destinataire) {
        depot.findByIdAndDestinataire(id, normaliser(destinataire))
            .orElseThrow(() -> new NoSuchElementException("Notification introuvable"))
            .marquerLue(clock.instant());
    }

    public int marquerToutesLues(Destinataire d) {
        copierNotificationsDuRessort(d);
        Integer n = nouvelleTransaction.execute(statut -> depot.marquerToutesLues(d.email(), clock.instant()));
        return n == null ? 0 : n;
    }

    /**
     * S32 - Copie pour ce magistrat les notifications récentes de son ressort qu'il n'a pas encore, une seule fois
     * (clé "ressort:&lt;id&gt;:&lt;empreinte de l'adresse&gt;") : chacun les lit et les marque lues pour lui seul. Dans
     * sa propre transaction : deux lectures simultanées du même magistrat (cloche et centre de notifications)
     * peuvent tenter la même copie ; la seconde échoue sans conséquence, la première l'a faite.
     */
    private void copierNotificationsDuRessort(Destinataire d) {
        if (d.ressort() == null) return;
        try {
            nouvelleTransaction.executeWithoutResult(statut -> {
                Set<String> deja = depot.clesCopiesRessort(d.email());
                String empreinte = empreinte(d.email());
                List<Notification> copies = ressorts.findTop100ByRessortOrderByCreeLeDescIdDesc(d.ressort()).stream()
                    .filter(n -> !deja.contains(cleCopie(n, empreinte)))
                    .map(n -> new Notification(cleCopie(n, empreinte), d.email(), n.getType(), n.getTitre(),
                        n.getMessage(), n.getLien(), n.getCreeLe()))
                    .toList();
                if (!copies.isEmpty()) depot.saveAllAndFlush(copies);
            });
        } catch (DataIntegrityViolationException copieConcurrente) {
            log.debug("Notifications du ressort {} déjà copiées par une lecture simultanée", d.ressort());
        }
    }

    private static String cleCopie(NotificationRessort n, String empreinte) {
        return PREFIXE_COPIE + n.getId() + ":" + empreinte;
    }

    /** 128 premiers bits du SHA-256 de l'adresse : la clé reste courte (80 caractères) et ne montre pas l'adresse. */
    static String empreinte(String email) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(email.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponible", e);
        }
    }

    private static String normaliser(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
