package ma.ensa.dop.assujettis.service;

import ma.ensa.dop.assujettis.config.ParametresLegauxConfig;
import ma.ensa.dop.assujettis.entity.Assujetti;
import ma.ensa.dop.assujettis.entity.ListeImport;
import ma.ensa.dop.assujettis.repository.AssujettiRepository;
import ma.ensa.dop.assujettis.repository.ListeImportRepository;
import ma.ensa.dop.commons.evenements.EnvoiRappels;
import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.RappelEcheance;
import ma.ensa.dop.commons.parametres.ParametresLegaux;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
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
    private static final Logger log = LoggerFactory.getLogger(RappelEcheanceService.class);

    private final AssujettiRepository assujettis;
    private final ListeImportRepository listes;
    private final ConformiteService conformite;
    private final ParametresLegaux parametres;
    private final EnvoiRappels envoi;

    public RappelEcheanceService(AssujettiRepository assujettis, ListeImportRepository listes,
                                 ConformiteService conformite, PublicateurEvenements publicateur,
                                 ParametresLegaux parametres, PlatformTransactionManager transactions, Clock clock,
                                 @Value("${spring.application.name:assujettis-service}") String service) {
        this.assujettis = assujettis;
        this.listes = listes;
        this.conformite = conformite;
        this.parametres = parametres;
        this.envoi = new EnvoiRappels(publicateur, transactions, clock, service);
    }

    /** Déclenchement planifié ("-" désactive la tâche, comme dans les tests). */
    @Scheduled(cron = "${dop.assujettis.rappels.cron:0 0 8 * * *}", zone = "Africa/Casablanca")
    public void rappelsPlanifies() {
        log.info("Rappels avant échéance : {} agent(s) prévenu(s)", envoyerRappels());
    }

    /** Prévient les agents dont l'échéance de déclaration initiale approche ; renvoie le nombre de rappels envoyés. */
    public int envoyerRappels() {
        EnvoiRappels.Fenetre fenetre = envoi.fenetre(parametres.valeur(ParametresLegauxConfig.DELAI_RAPPEL_ECHEANCE));
        return envoi.pourChacun(assujettis.idsARappeler(fenetre.debut(), fenetre.fin()), id -> rappeler(id, fenetre));
    }

    private boolean rappeler(long id, EnvoiRappels.Fenetre fenetre) {
        // Relue dans la transaction : la fiche a pu être réimportée (autre échéance, autre liste) depuis la recherche.
        Assujetti a = assujettis.findById(id).filter(f -> fenetre.contient(f.getEcheanceDeclaration())).orElse(null);
        if (a == null || !listeValidee(a) || aDejaDepose(a)) return false;

        LocalDate echeance = a.getEcheanceDeclaration();
        if (assujettis.noterRappel(id, echeance) != 1) return false;     // déjà parti (autre exemplaire)

        envoi.publier(RappelEcheance.declarationInitiale(id, a.getEmail(), echeance, envoi.maintenant()),
            "/assujettis/" + id, "declaration initiale, echeance=" + echeance);
        log.info("Agent {} prévenu de l'échéance de sa déclaration initiale ({})", id, echeance);
        return true;
    }

    private boolean listeValidee(Assujetti a) {
        return listes.findById(a.getImportId()).map(ListeImport::estValidee).orElse(false);
    }

    private boolean aDejaDepose(Assujetti a) {
        return conformite.depotDe(a, conformite.derniersDepots(List.of(a.getEmail()))).isPresent();
    }
}
