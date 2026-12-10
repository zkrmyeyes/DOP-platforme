package ma.ensa.dop.declaration.service;

import ma.ensa.dop.commons.evenements.EnvoiRappels;
import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.RappelEcheance;
import ma.ensa.dop.commons.parametres.ParametresLegaux;
import ma.ensa.dop.declaration.config.ParametresLegauxConfig;
import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.entity.StatutDeclaration;
import ma.ensa.dop.declaration.entity.TypeDeclaration;
import ma.ensa.dop.declaration.repository.DeclarationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.LocalDate;

/**
 * S37 - Rappel avant l'échéance d'une déclaration de cessation encore en brouillon (tâche planifiée, 8 h heure du
 * Maroc par défaut). L'échéance est celle de S66 (date de cessation + délai légal) ; le déclarant est prévenu une fois,
 * N jours avant (15 par défaut, modifiable par l'administrateur), par l'annonce "echeance.rappel" (notification et
 * courriel), et le rappel est tracé dans l'audit. Une date de cessation corrigée donne une nouvelle échéance, donc un
 * nouveau rappel. La tâche est idempotente : un passage manqué est rattrapé par le suivant tant que l'échéance n'est
 * pas passée, et la mise à jour conditionnelle du brouillon garantit un seul rappel, même avec plusieurs exemplaires
 * du service. Elle ne change pas la version du brouillon : l'onglet ouvert du déclarant reste valide.
 */
@Service
public class RappelEcheanceService {
    private static final Logger log = LoggerFactory.getLogger(RappelEcheanceService.class);

    private final DeclarationRepository declarations;
    private final ParametresLegaux parametres;
    private final EnvoiRappels envoi;

    public RappelEcheanceService(DeclarationRepository declarations, PublicateurEvenements publicateur,
                                 ParametresLegaux parametres, PlatformTransactionManager transactions, Clock clock,
                                 @Value("${spring.application.name:declaration-service}") String service) {
        this.declarations = declarations;
        this.parametres = parametres;
        this.envoi = new EnvoiRappels(publicateur, transactions, clock, service);
    }

    /** Déclenchement planifié ("-" désactive la tâche, comme dans les tests). */
    @Scheduled(cron = "${dop.declaration.rappels.cron:0 0 8 * * *}", zone = "Africa/Casablanca")
    public void rappelsPlanifies() {
        log.info("Rappels avant échéance de cessation : {} déclarant(s) prévenu(s)", envoyerRappels());
    }

    /** Prévient les déclarants dont l'échéance de cessation approche ; renvoie le nombre de rappels envoyés. */
    public int envoyerRappels() {
        EnvoiRappels.Fenetre fenetre = envoi.fenetre(parametres.valeur(ParametresLegauxConfig.DELAI_RAPPEL_ECHEANCE));
        return envoi.pourChacun(declarations.idsARappeler(TypeDeclaration.CESSATION, StatutDeclaration.BROUILLON,
            fenetre.debut(), fenetre.fin()), id -> rappeler(id, fenetre));
    }

    private boolean rappeler(long id, EnvoiRappels.Fenetre fenetre) {
        // Mise à jour conditionnelle d'abord, verrou de ligne jusqu'à la fin de la transaction : toujours un brouillon
        // (il a pu être déposé depuis la recherche), échéance actuelle (date de cessation peut-être corrigée) dans la
        // fenêtre et pas encore rappelée. Un seul rappel par échéance, même avec plusieurs exemplaires du service.
        if (declarations.noterRappel(id, StatutDeclaration.BROUILLON, fenetre.debut(), fenetre.fin()) != 1) return false;

        Declaration d = declarations.findById(id).orElseThrow();
        LocalDate echeance = d.getEcheanceDepot();
        envoi.publier(RappelEcheance.cessation(id, d.getDeclarantEmail(), echeance, envoi.maintenant()),
            "/declarations/" + id, "declaration de cessation, echeance=" + echeance);
        log.info("Déclaration de cessation {} : déclarant prévenu de l'échéance ({})", id, echeance);
        return true;
    }
}
