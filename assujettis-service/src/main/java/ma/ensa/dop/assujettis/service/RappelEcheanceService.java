package ma.ensa.dop.assujettis.service;

import ma.ensa.dop.assujettis.config.ParametresLegauxConfig;
import ma.ensa.dop.assujettis.entity.Assujetti;
import ma.ensa.dop.assujettis.entity.ListeImport;
import ma.ensa.dop.assujettis.repository.AssujettiRepository;
import ma.ensa.dop.assujettis.repository.ListeImportRepository;
import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.RappelEcheance;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import ma.ensa.dop.commons.journal.MessageAudit;
import ma.ensa.dop.commons.parametres.ParametresLegaux;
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
import java.util.List;

/**
 * S37 - Rappel avant l'échéance de la déclaration initiale (tâche planifiée, 8 h heure du Maroc par défaut).
 * Un agent est prévenu une fois, N jours avant son échéance (15 par défaut, modifiable par l'administrateur), si :
 * - il figure sur une liste validée par l'autorité de tutelle (S70) ;
 * - il n'a encore déposé aucune déclaration depuis son entrée en fonction (S47).
 * Le rappel part par l'annonce "echeance.rappel" (notification et courriel, S37) et il est tracé dans l'audit.
 * Une échéance recalculée (fiche réimportée avec une autre date d'entrée) appelle un nouveau rappel. La tâche est
 * idempotente : un passage manqué (service arrêté à 8 h) est rattrapé par le suivant, tant que l'échéance n'est pas
 * passée ; la mise à jour conditionnelle de la fiche garantit un seul rappel, même avec plusieurs exemplaires du service.
 */
@Service
public class RappelEcheanceService {
    static final String ACTION = "RAPPEL_ECHEANCE";
    private static final Logger log = LoggerFactory.getLogger(RappelEcheanceService.class);

    private final AssujettiRepository assujettis;
    private final ListeImportRepository listes;
    private final ConformiteService conformite;
    private final PublicateurEvenements publicateur;
    private final ParametresLegaux parametres;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final String service;

    public RappelEcheanceService(AssujettiRepository assujettis, ListeImportRepository listes,
                                 ConformiteService conformite, PublicateurEvenements publicateur,
                                 ParametresLegaux parametres, PlatformTransactionManager transactions, Clock clock,
                                 @Value("${spring.application.name:assujettis-service}") String service) {
        this.assujettis = assujettis;
        this.listes = listes;
        this.conformite = conformite;
        this.publicateur = publicateur;
        this.parametres = parametres;
        this.transactions = new TransactionTemplate(transactions);
        this.clock = clock;
        this.service = service;
    }

    /** Déclenchement planifié ("-" désactive la tâche, comme dans les tests). */
    @Scheduled(cron = "${dop.assujettis.rappels.cron:0 0 8 * * *}", zone = "Africa/Casablanca")
    public void rappelsPlanifies() {
        int n = envoyerRappels();
        log.info("Rappels avant échéance : {} agent(s) prévenu(s)", n);
    }

    /** Prévient les agents dont l'échéance de déclaration initiale approche ; renvoie le nombre de rappels envoyés. */
    public int envoyerRappels() {
        LocalDate aujourdhui = LocalDate.now(clock);
        LocalDate limite = aujourdhui.plusDays(parametres.valeur(ParametresLegauxConfig.DELAI_RAPPEL_ECHEANCE));
        int envoyes = 0;
        for (Long id : assujettis.idsARappeler(aujourdhui, limite)) {
            if (Boolean.TRUE.equals(transactions.execute(statut -> rappeler(id, aujourdhui, limite)))) envoyes++;
        }
        return envoyes;
    }

    private boolean rappeler(Long id, LocalDate aujourdhui, LocalDate limite) {
        // Revérifié dans la transaction : la fiche a pu être réimportée depuis la recherche.
        Assujetti a = assujettis.findById(id).orElse(null);
        if (a == null || !a.rappelAEnvoyer()) return false;
        LocalDate echeance = a.getEcheanceDeclaration();
        if (echeance.isBefore(aujourdhui) || echeance.isAfter(limite)) return false;
        if (!listes.findById(a.getImportId()).map(ListeImport::estValidee).orElse(false)) return false;
        if (conformite.depotDe(a, conformite.derniersDepots(List.of(a.getEmail()))).isPresent()) return false;

        if (assujettis.noterRappel(a.getId(), echeance) != 1) return false;     // déjà parti (autre exemplaire)

        Instant maintenant = clock.instant();
        publicateur.publier(TopologieAmqp.CLE_RAPPEL_ECHEANCE,
            RappelEcheance.declarationInitiale(a.getId(), a.getEmail(), echeance, maintenant));
        publicateur.publier(TopologieAmqp.cleAudit(service), MessageAudit.systeme(service, ACTION,
            "/assujettis/" + a.getId(), maintenant, "declaration initiale, echeance=" + echeance));
        log.info("Agent {} prévenu de l'échéance de sa déclaration initiale ({})", a.getId(), echeance);
        return true;
    }
}
