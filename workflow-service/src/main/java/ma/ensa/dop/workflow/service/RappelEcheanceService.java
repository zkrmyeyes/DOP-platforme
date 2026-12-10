package ma.ensa.dop.workflow.service;

import ma.ensa.dop.commons.evenements.EnvoiRappels;
import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.RappelEcheance;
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
    private static final Logger log = LoggerFactory.getLogger(RappelEcheanceService.class);

    private final ObservationRepository observations;
    private final ParametresLegaux parametres;
    private final EnvoiRappels envoi;

    public RappelEcheanceService(ObservationRepository observations, PublicateurEvenements publicateur,
                                 ParametresLegaux parametres, PlatformTransactionManager transactions, Clock clock,
                                 @Value("${spring.application.name:workflow-service}") String service) {
        this.observations = observations;
        this.parametres = parametres;
        this.envoi = new EnvoiRappels(publicateur, transactions, clock, service);
    }

    /** Déclenchement planifié ("-" désactive la tâche, comme dans les tests). */
    @Scheduled(cron = "${dop.workflow.rappels.cron:0 0 8 * * *}", zone = "Africa/Casablanca")
    public void rappelsPlanifies() {
        log.info("Rappels avant échéance : {} déclarant(s) prévenu(s)", envoyerRappels());
    }

    /** Prévient les déclarants dont une réponse ou une régularisation est attendue bientôt ; renvoie le nombre de rappels. */
    public int envoyerRappels() {
        EnvoiRappels.Fenetre fenetre = envoi.fenetre(parametres.valeur(ParametresLegauxConfig.DELAI_RAPPEL_ECHEANCE));
        int reponses = envoi.pourChacun(observations.idsReponsesARappeler(fenetre.debut(), fenetre.fin(),
            StatutDossier.OBSERVATION_EMISE), this::rappelerReponse);
        return reponses + envoi.pourChacun(observations.idsRegularisationsARappeler(fenetre.debut(), fenetre.fin(),
            StatutDossier.MISE_EN_DEMEURE), this::rappelerRegularisation);
    }

    /*
     * Mise à jour conditionnelle d'abord, verrou de ligne jusqu'à la fin de la transaction : le déclarant a pu répondre
     * (ou le dossier changer de statut) depuis la recherche. Un seul rappel de chaque sorte par observation, même avec
     * plusieurs exemplaires du service. L'échéance d'une observation ne change jamais.
     */
    private boolean rappelerReponse(long id) {
        Instant maintenant = envoi.maintenant();
        if (observations.noterRappelReponse(id, maintenant, StatutDossier.OBSERVATION_EMISE) != 1) return false;

        Observation o = observations.findById(id).orElseThrow();
        Dossier d = o.getDossier();
        envoi.publier(RappelEcheance.reponseObservation(id, d.getDeclarationId(), d.getNumeroDepot(),
                d.getDeclarantEmail(), o.getEcheance(), maintenant),
            "/dossiers/" + d.getId(), "reponse, observation=" + id + ", echeance=" + o.getEcheance());
        log.info("Dossier {} : déclarant prévenu de l'échéance de réponse ({})", d.getId(), o.getEcheance());
        return true;
    }

    private boolean rappelerRegularisation(long id) {
        Instant maintenant = envoi.maintenant();
        if (observations.noterRappelRegularisation(id, maintenant, StatutDossier.MISE_EN_DEMEURE) != 1) return false;

        Observation o = observations.findById(id).orElseThrow();
        Dossier d = o.getDossier();
        LocalDate echeance = o.getEcheanceRegularisation();
        envoi.publier(RappelEcheance.regularisation(id, d.getDeclarationId(), d.getNumeroDepot(),
                d.getDeclarantEmail(), echeance, maintenant),
            "/dossiers/" + d.getId(), "regularisation, observation=" + id + ", echeance=" + echeance);
        log.info("Dossier {} : déclarant prévenu de la fin du délai de régularisation ({})", d.getId(), echeance);
        return true;
    }
}
