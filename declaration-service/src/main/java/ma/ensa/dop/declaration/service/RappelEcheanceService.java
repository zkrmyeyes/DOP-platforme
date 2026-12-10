package ma.ensa.dop.declaration.service;

import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.RappelEcheance;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import ma.ensa.dop.commons.journal.MessageAudit;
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
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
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
    static final String ACTION = "RAPPEL_ECHEANCE";
    private static final Logger log = LoggerFactory.getLogger(RappelEcheanceService.class);

    private final DeclarationRepository declarations;
    private final PublicateurEvenements publicateur;
    private final ParametresLegaux parametres;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final String service;

    public RappelEcheanceService(DeclarationRepository declarations, PublicateurEvenements publicateur,
                                 ParametresLegaux parametres, PlatformTransactionManager transactions, Clock clock,
                                 @Value("${spring.application.name:declaration-service}") String service) {
        this.declarations = declarations;
        this.publicateur = publicateur;
        this.parametres = parametres;
        this.transactions = new TransactionTemplate(transactions);
        this.clock = clock;
        this.service = service;
    }

    /** Déclenchement planifié ("-" désactive la tâche, comme dans les tests). */
    @Scheduled(cron = "${dop.declaration.rappels.cron:0 0 8 * * *}", zone = "Africa/Casablanca")
    public void rappelsPlanifies() {
        int n = envoyerRappels();
        log.info("Rappels avant échéance de cessation : {} déclarant(s) prévenu(s)", n);
    }

    /** Prévient les déclarants dont l'échéance de cessation approche ; renvoie le nombre de rappels envoyés. */
    public int envoyerRappels() {
        LocalDate aujourdhui = LocalDate.now(clock);
        LocalDate limite = aujourdhui.plusDays(parametres.valeur(ParametresLegauxConfig.DELAI_RAPPEL_ECHEANCE));
        int envoyes = 0;
        for (Long id : declarations.idsARappeler(TypeDeclaration.CESSATION, StatutDeclaration.BROUILLON, aujourdhui, limite)) {
            if (Boolean.TRUE.equals(transactions.execute(statut -> rappeler(id, aujourdhui, limite)))) envoyes++;
        }
        return envoyes;
    }

    private boolean rappeler(Long id, LocalDate aujourdhui, LocalDate limite) {
        // Revérifié dans la transaction : le brouillon a pu être déposé ou sa date corrigée depuis la recherche.
        Declaration d = declarations.findById(id).orElse(null);
        if (d == null || !d.estBrouillon() || d.getType() != TypeDeclaration.CESSATION) return false;
        LocalDate echeance = d.getEcheanceDepot();
        if (echeance == null || echeance.isBefore(aujourdhui) || echeance.isAfter(limite)) return false;

        if (declarations.noterRappel(id, echeance, StatutDeclaration.BROUILLON) != 1) return false;   // déjà parti

        Instant maintenant = clock.instant();
        publicateur.publier(TopologieAmqp.CLE_RAPPEL_ECHEANCE,
            RappelEcheance.cessation(id, d.getDeclarantEmail(), echeance, maintenant));
        publicateur.publier(TopologieAmqp.cleAudit(service), MessageAudit.systeme(service, ACTION,
            "/declarations/" + id, maintenant, "declaration de cessation, echeance=" + echeance));
        log.info("Déclaration de cessation {} : déclarant prévenu de l'échéance ({})", id, echeance);
        return true;
    }
}
