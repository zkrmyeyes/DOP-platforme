package ma.ensa.dop.workflow.service;

import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.RappelEcheance;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import ma.ensa.dop.commons.journal.MessageAudit;
import ma.ensa.dop.commons.parametres.ParametresLegaux;
import ma.ensa.dop.workflow.config.ParametresLegauxConfig;
import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.Observation;
import ma.ensa.dop.workflow.entity.StatutDossier;
import ma.ensa.dop.workflow.repository.ObservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;

/**
 * S37 - Rappels avant échéance au déclarant (tâche planifiée, 8 h heure du Maroc par défaut), N jours avant
 * (15 par défaut, modifiable par l'administrateur) :
 * - observation sans réponse (S27/S28) : rappel avant l'échéance de réponse ;
 * - mise en demeure non régularisée (S29) : rappel avant la fin du délai de régularisation, ensuite le dossier peut
 *   être transmis au parquet (S72).
 * Un rappel de chaque sorte au plus par observation, par l'annonce "echeance.rappel" (notification et courriel),
 * tracé dans l'audit. La tâche ne change ni le dossier ni son statut : les mises à jour conditionnelles de
 * l'observation garantissent un seul rappel, même avec plusieurs exemplaires du service, et un passage manqué est
 * rattrapé par le suivant tant que l'échéance n'est pas passée.
 */
@Service
public class RappelEcheanceService {
    static final String ACTION = "RAPPEL_ECHEANCE";
    private static final Logger log = LoggerFactory.getLogger(RappelEcheanceService.class);

    private final ObservationRepository observations;
    private final PublicateurEvenements publicateur;
    private final ParametresLegaux parametres;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final String service;

    public RappelEcheanceService(ObservationRepository observations, PublicateurEvenements publicateur,
                                 ParametresLegaux parametres, PlatformTransactionManager transactions, Clock clock,
                                 @Value("${spring.application.name:workflow-service}") String service) {
        this.observations = observations;
        this.publicateur = publicateur;
        this.parametres = parametres;
        this.transactions = new TransactionTemplate(transactions);
        this.clock = clock;
        this.service = service;
    }

    /** Déclenchement planifié ("-" désactive la tâche, comme dans les tests). */
    @Scheduled(cron = "${dop.workflow.rappels.cron:0 0 8 * * *}", zone = "Africa/Casablanca")
    public void rappelsPlanifies() {
        int n = envoyerRappels();
        log.info("Rappels avant échéance : {} déclarant(s) prévenu(s)", n);
    }

    /** Prévient les déclarants dont une réponse ou une régularisation est attendue bientôt ; renvoie le nombre de rappels. */
    public int envoyerRappels() {
        LocalDate aujourdhui = LocalDate.ofInstant(clock.instant(), clock.getZone());
        LocalDate limite = aujourdhui.plusDays(parametres.valeur(ParametresLegauxConfig.DELAI_RAPPEL_ECHEANCE));
        int envoyes = 0;
        for (Long id : observations.idsReponsesARappeler(aujourdhui, limite, StatutDossier.OBSERVATION_EMISE)) {
            if (Boolean.TRUE.equals(transactions.execute(statut -> rappelerReponse(id, aujourdhui, limite)))) envoyes++;
        }
        for (Long id : observations.idsRegularisationsARappeler(aujourdhui, limite, StatutDossier.MISE_EN_DEMEURE)) {
            if (Boolean.TRUE.equals(transactions.execute(statut -> rappelerRegularisation(id, aujourdhui, limite)))) envoyes++;
        }
        return envoyes;
    }

    private boolean rappelerReponse(Long id, LocalDate aujourdhui, LocalDate limite) {
        // Revérifié dans la transaction : le déclarant a pu répondre depuis la recherche.
        Observation o = observations.findById(id).orElse(null);
        if (o == null || !o.enAttente() || o.misEnDemeure() || horsFenetre(o.getEcheance(), aujourdhui, limite)) return false;
        Dossier d = o.getDossier();
        if (d.getStatut() != StatutDossier.OBSERVATION_EMISE) return false;
        Instant maintenant = clock.instant();
        if (observations.noterRappelReponse(id, maintenant) != 1) return false;     // déjà parti (autre exemplaire)

        publicateur.publier(TopologieAmqp.CLE_RAPPEL_ECHEANCE, RappelEcheance.reponseObservation(o.getId(),
            d.getDeclarationId(), d.getNumeroDepot(), d.getDeclarantEmail(), o.getEcheance(), maintenant));
        auditer(d, maintenant, "reponse, observation=" + o.getId() + ", echeance=" + o.getEcheance());
        return true;
    }

    private boolean rappelerRegularisation(Long id, LocalDate aujourdhui, LocalDate limite) {
        Observation o = observations.findById(id).orElse(null);
        if (o == null || !o.enAttente() || !o.misEnDemeure()
            || horsFenetre(o.getEcheanceRegularisation(), aujourdhui, limite)) return false;
        Dossier d = o.getDossier();
        if (d.getStatut() != StatutDossier.MISE_EN_DEMEURE) return false;
        Instant maintenant = clock.instant();
        if (observations.noterRappelRegularisation(id, maintenant) != 1) return false;

        publicateur.publier(TopologieAmqp.CLE_RAPPEL_ECHEANCE, RappelEcheance.regularisation(o.getId(),
            d.getDeclarationId(), d.getNumeroDepot(), d.getDeclarantEmail(), o.getEcheanceRegularisation(), maintenant));
        auditer(d, maintenant, "regularisation, observation=" + o.getId() + ", echeance=" + o.getEcheanceRegularisation());
        return true;
    }

    private static boolean horsFenetre(LocalDate echeance, LocalDate aujourdhui, LocalDate limite) {
        return echeance == null || echeance.isBefore(aujourdhui) || echeance.isAfter(limite);
    }

    private void auditer(Dossier d, Instant maintenant, String details) {
        publicateur.publier(TopologieAmqp.cleAudit(service), MessageAudit.systeme(service, ACTION,
            "/dossiers/" + d.getId(), maintenant, details));
        log.info("Dossier {} : déclarant prévenu ({})", d.getId(), details);
    }
}
