package ma.ensa.dop.commons.evenements;

import ma.ensa.dop.commons.journal.MessageAudit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.function.LongPredicate;

/**
 * S37 - Socle commun des tâches de rappel avant échéance (assujettis-service, declaration-service, workflow-service) :
 * - la fenêtre du jour : les échéances d'aujourd'hui (fuseau de l'horloge du service) à aujourd'hui + N jours ;
 * - une transaction par élément : un rappel en échec est annulé avec sa mise à jour conditionnelle, il n'empêche pas
 *   les autres et il est retenté au passage suivant ;
 * - la publication du rappel et de sa trace d'audit dans cette transaction (boîte d'envoi, S62) : pas de rappel sans
 *   trace, ni de trace sans rappel.
 * Chaque service garde sa recherche des échéances proches et sa mise à jour conditionnelle (un seul rappel par
 * échéance, même avec plusieurs exemplaires du service).
 */
public class EnvoiRappels {
    /** Action système tracée dans l'audit. */
    public static final String ACTION = "RAPPEL_ECHEANCE";
    private static final Logger log = LoggerFactory.getLogger(EnvoiRappels.class);

    private final PublicateurEvenements publicateur;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final String service;

    public EnvoiRappels(PublicateurEvenements publicateur, PlatformTransactionManager transactions, Clock clock,
                        String service) {
        this.publicateur = publicateur;
        this.transactions = new TransactionTemplate(transactions);
        this.clock = clock;
        this.service = service;
    }

    /** Fenêtre du jour : échéances d'aujourd'hui à aujourd'hui + {@code delaiJours}, bornes incluses. */
    public Fenetre fenetre(int delaiJours) {
        LocalDate aujourdhui = LocalDate.now(clock);
        return new Fenetre(aujourdhui, aujourdhui.plusDays(delaiJours));
    }

    /**
     * Traite chaque élément dans sa propre transaction ; {@code rappeler} renvoie vrai quand un rappel est parti.
     * Renvoie le nombre de rappels envoyés.
     */
    public int pourChacun(Collection<Long> ids, LongPredicate rappeler) {
        int envoyes = 0;
        for (long id : ids) {
            try {
                if (Boolean.TRUE.equals(transactions.execute(statut -> rappeler.test(id)))) envoyes++;
            } catch (RuntimeException e) {
                log.warn("Rappel avant échéance non envoyé pour l'élément {} : retenté au prochain passage", id, e);
            }
        }
        return envoyes;
    }

    /** Moment du rappel, selon l'horloge du service. */
    public Instant maintenant() {
        return clock.instant();
    }

    /** Publie le rappel et sa trace d'audit ; à appeler dans la transaction de l'élément. */
    public void publier(RappelEcheance rappel, String ressource, String details) {
        publicateur.publier(TopologieAmqp.CLE_RAPPEL_ECHEANCE, rappel);
        publicateur.publier(TopologieAmqp.cleAudit(service),
            MessageAudit.systeme(service, ACTION, ressource, rappel.emisLe(), details));
    }

    /** Fenêtre de rappel, bornes incluses. */
    public record Fenetre(LocalDate debut, LocalDate fin) {
        /** Vrai si l'échéance tombe dans la fenêtre ; une échéance absente n'y tombe jamais. */
        public boolean contient(LocalDate echeance) {
            return echeance != null && !echeance.isBefore(debut) && !echeance.isAfter(fin);
        }
    }
}
