package ma.ensa.dop.workflow.service;

import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.EtapeDossier;
import ma.ensa.dop.workflow.entity.NiveauRisque;
import ma.ensa.dop.workflow.entity.Rapprochement;
import ma.ensa.dop.workflow.entity.SourceAdministration;
import ma.ensa.dop.workflow.entity.StatutEcart;
import ma.ensa.dop.workflow.evenement.EcartsDetectes;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.EcartRepository;
import ma.ensa.dop.workflow.repository.EtapeDossierRepository;
import ma.ensa.dop.workflow.repository.RapprochementRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * S31/S32 - Lien entre les dossiers de suivi et les rapprochements reçus de reconciliation-service.
 * <p>
 * Le rapprochement est rattaché UNE fois au dossier de la même déclaration : étape dans l'historique du dossier
 * (acteur "systeme", statut inchangé, avec le score de risque, S34) et, s'il a trouvé des écarts, annonce
 * "rapprochement.ecarts-detectes" pour
 * prévenir les magistrats du ressort (S32, notification-service). Le résultat et le dépôt arrivent dans un ordre
 * quelconque : rattachement à la réception du résultat si le dossier est déjà ouvert, à l'ouverture du dossier sinon.
 * S'ils arrivent au même instant, aucune des deux transactions ne voit l'autre : la tâche planifiée de rattrapage
 * (toutes les 5 minutes par défaut) s'en charge.
 */
@Component
public class RapprochementsDossiers {
    private static final Logger log = LoggerFactory.getLogger(RapprochementsDossiers.class);

    private final RapprochementRepository rapprochements;
    private final EcartRepository ecarts;
    private final DossierRepository dossiers;
    private final EtapeDossierRepository etapes;
    private final PublicateurEvenements publicateur;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public RapprochementsDossiers(RapprochementRepository rapprochements, EcartRepository ecarts,
                                  DossierRepository dossiers, EtapeDossierRepository etapes,
                                  PublicateurEvenements publicateur, PlatformTransactionManager transactions, Clock clock) {
        this.rapprochements = rapprochements;
        this.ecarts = ecarts;
        this.dossiers = dossiers;
        this.etapes = etapes;
        this.publicateur = publicateur;
        this.transactions = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    /** S25 - À l'ouverture du dossier (même transaction) : rattache le rapprochement déjà reçu, s'il y en a un. */
    void apresOuverture(Dossier d) {
        rapprochements.findByDeclarationId(d.getDeclarationId()).ifPresent(r -> rattacher(r, d));
    }

    /**
     * Rattache le rapprochement à son dossier, sauf si c'est déjà fait (réservation en base : une seule transaction y
     * parvient). Renvoie vrai s'il vient de l'être. L'entité {@code r} garde en mémoire l'ancienne valeur de
     * "annonce_le" : elle n'est pas modifiée ensuite dans la transaction, la base fait foi.
     */
    boolean rattacher(Rapprochement r, Dossier d) {
        Instant maintenant = clock.instant();
        if (rapprochements.reserverRattachement(r.getId(), maintenant) == 0) return false;
        int nombre = (int) ecarts.countByRapprochementId(r.getId());
        String sources = r.getSources().stream().map(SourceAdministration::name).collect(Collectors.joining(", "));
        String resultat = switch (nombre) {
            case 0 -> "aucun écart";
            case 1 -> "1 écart à examiner";
            default -> nombre + " écarts à examiner";
        };
        if (r.getScoreRisque() != null && r.getNiveauRisque() != null)
            resultat += " ; score de risque " + r.getScoreRisque() + "/100 ("
                + r.getNiveauRisque().libelle().toLowerCase(Locale.ROOT) + ")";
        etapes.save(new EtapeDossier(d, d.getStatut(), d.getStatut(), DossierService.SYSTEME, maintenant,
            "Rapprochement avec les administrations (" + sources + ") : " + resultat));
        if (nombre > 0)
            publicateur.publier(TopologieAmqp.CLE_ECARTS_DETECTES, new EcartsDetectes(d.getId(), d.getDeclarationId(),
                d.getNumeroDepot(), d.getRessort(), nombre, maintenant));
        log.info("Rapprochement {} rattaché au dossier {} ({} écart(s))", r.getId(), d.getId(), nombre);
        return true;
    }

    /** Rattrapage planifié ("-" désactive la tâche, comme dans les tests). */
    @Scheduled(cron = "${dop.workflow.rapprochements.cron:0 */5 * * * *}", zone = "Africa/Casablanca")
    public void rattrapagePlanifie() {
        int n = rattacherEnAttente();
        if (n > 0) log.info("Rattrapage : {} rapprochement(s) rattaché(s) à leur dossier", n);
    }

    /** Rattache les rapprochements dont le dossier a été ouvert sans les voir ; chacun dans sa propre transaction. */
    public int rattacherEnAttente() {
        int n = 0;
        for (Long id : rapprochements.idsARattacher()) {
            Boolean fait = transactions.execute(statut -> rapprochements.findById(id)
                .flatMap(r -> dossiers.findByDeclarationId(r.getDeclarationId()).map(d -> rattacher(r, d)))
                .orElse(false));
            if (Boolean.TRUE.equals(fait)) n++;
        }
        return n;
    }

    /** S32/S35 - Pour une ligne de la liste des dossiers : écarts encore à examiner et score de risque (ou null). */
    record Etat(int aExaminer, Integer scoreRisque, NiveauRisque niveauRisque) {}

    /**
     * S32/S35 - Pour la liste des dossiers : état du rapprochement par déclaration. Une déclaration absente de la
     * réponse n'a pas encore de rapprochement.
     */
    Map<Long, Etat> etats(Collection<Long> declarations) {
        Map<Long, Etat> resultat = new HashMap<>();
        if (declarations.isEmpty()) return resultat;
        ecarts.compterParDeclaration(declarations, StatutEcart.A_EXAMINER)
            .forEach(c -> resultat.put(c.getDeclarationId(),
                new Etat(c.getNombre().intValue(), c.getScoreRisque(), c.getNiveauRisque())));
        return resultat;
    }
}
