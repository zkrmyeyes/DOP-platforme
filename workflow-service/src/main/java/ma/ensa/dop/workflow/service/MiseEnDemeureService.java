package ma.ensa.dop.workflow.service;

import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import ma.ensa.dop.commons.journal.MessageAudit;
import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.Observation;
import ma.ensa.dop.workflow.entity.StatutDossier;
import ma.ensa.dop.workflow.evenement.MiseEnDemeure;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.ObservationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * S29 - Contrôle quotidien des délais (tâche planifiée, 2 h du matin heure du Maroc par défaut) : chaque observation
 * restée sans réponse après son échéance (60 jours par défaut) vaut mise en demeure du déclarant.
 * - le dossier passe "Mise en demeure", l'étape est historisée (acteur "systeme") ;
 * - un délai de régularisation court (60 jours par défaut, dop.legal.delai-regularisation-jours) ;
 * - le déclarant est prévenu (annonce "dossier.mise-en-demeure", S71) et l'action est tracée dans l'audit.
 * Chaque observation est traitée dans sa propre transaction : un dossier modifié au même moment (réponse du
 * déclarant, autre instance du service) est laissé en l'état et revu au contrôle suivant. Le contrôle est
 * idempotent : un contrôle manqué (service arrêté à 2 h) est rattrapé par le suivant.
 */
@Service
public class MiseEnDemeureService {
    static final String ACTION = "MISE_EN_DEMEURE";
    private static final Logger log = LoggerFactory.getLogger(MiseEnDemeureService.class);

    private final ObservationRepository observations;
    private final DossierRepository dossiers;
    private final DossierService cycle;
    private final PublicateurEvenements publicateur;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final int delaiRegularisationJours;
    private final String service;

    public MiseEnDemeureService(ObservationRepository observations, DossierRepository dossiers, DossierService cycle,
                                PublicateurEvenements publicateur, PlatformTransactionManager transactions, Clock clock,
                                @Value("${dop.legal.delai-regularisation-jours:60}") int delaiRegularisationJours,
                                @Value("${spring.application.name:workflow-service}") String service) {
        this.observations = observations;
        this.dossiers = dossiers;
        this.cycle = cycle;
        this.publicateur = publicateur;
        this.transactions = new TransactionTemplate(transactions);
        this.clock = clock;
        if (delaiRegularisationJours < 0)
            throw new IllegalArgumentException("dop.legal.delai-regularisation-jours doit être positif ou nul");
        this.delaiRegularisationJours = delaiRegularisationJours;
        this.service = service;
    }

    /** Déclenchement planifié ("-" désactive la tâche, comme dans les tests). */
    @Scheduled(cron = "${dop.workflow.controle-delais.cron:0 0 2 * * *}", zone = "Africa/Casablanca")
    public void controlePlanifie() {
        int n = verifierDelais();
        log.info("Contrôle des délais : {} mise(s) en demeure", n);
    }

    /** Met en demeure les déclarants dont l'observation est restée sans réponse ; renvoie le nombre de dossiers. */
    public int verifierDelais() {
        LocalDate aujourdhui = LocalDate.ofInstant(clock.instant(), clock.getZone());
        List<Long> enRetard = observations.idsSansReponseApresEcheance(aujourdhui, StatutDossier.OBSERVATION_EMISE);
        int misesEnDemeure = 0;
        for (Long id : enRetard) {
            try {
                if (Boolean.TRUE.equals(transactions.execute(statut -> mettreEnDemeure(id)))) misesEnDemeure++;
            } catch (OptimisticLockingFailureException e) {
                log.info("Observation {} : dossier modifié au même moment, mise en demeure revue au prochain contrôle", id);
            }
        }
        return misesEnDemeure;
    }

    private boolean mettreEnDemeure(Long observationId) {
        Observation o = observations.findById(observationId).orElse(null);
        Instant maintenant = clock.instant();
        LocalDate aujourdhui = LocalDate.ofInstant(maintenant, clock.getZone());
        // Revérifié dans la transaction : le déclarant a pu répondre depuis la recherche.
        if (o == null || !o.enAttente() || o.misEnDemeure() || !aujourdhui.isAfter(o.getEcheance())) return false;
        Dossier d = o.getDossier();
        if (d.getStatut() != StatutDossier.OBSERVATION_EMISE) return false;

        LocalDate limite = aujourdhui.plusDays(delaiRegularisationJours);
        o.mettreEnDemeure(maintenant, limite);
        d.mettreEnDemeure(maintenant);
        cycle.historiser(d, StatutDossier.OBSERVATION_EMISE, DossierService.SYSTEME, maintenant,
            "Mise en demeure : aucune réponse à l'échéance du " + DossierService.DATE.format(o.getEcheance())
                + ", régularisation attendue au plus tard le " + DossierService.DATE.format(limite));
        publicateur.publier(TopologieAmqp.CLE_MISE_EN_DEMEURE, new MiseEnDemeure(d.getId(), d.getDeclarationId(),
            d.getNumeroDepot(), d.getDeclarantEmail(), o.getId(), o.getEcheance(), maintenant, limite));
        publicateur.publier(TopologieAmqp.cleAudit(service), MessageAudit.systeme(service, ACTION,
            "/dossiers/" + d.getId(), maintenant, "observation=" + o.getId()));
        dossiers.saveAndFlush(d);
        log.info("Dossier {} mis en demeure (observation {}, échéance {}), régularisation jusqu'au {}",
            d.getId(), o.getId(), o.getEcheance(), limite);
        return true;
    }
}
