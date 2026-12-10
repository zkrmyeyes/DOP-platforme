package ma.ensa.dop.workflow.service;

import ma.ensa.dop.workflow.amqp.DepotDeclaration;
import ma.ensa.dop.workflow.dto.DossierResponse;
import ma.ensa.dop.workflow.dto.DossierResume;
import ma.ensa.dop.workflow.dto.EtapeResponse;
import ma.ensa.dop.workflow.dto.PageDossiers;
import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.EtapeDossier;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.StatutDossier;
import ma.ensa.dop.workflow.exception.DossierIntrouvableException;
import ma.ensa.dop.workflow.exception.ParametreInvalideException;
import ma.ensa.dop.workflow.exception.RessortManquantException;
import ma.ensa.dop.workflow.exception.TransitionInterditeException;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.EtapeDossierRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Cycle de vie d'un dossier de suivi.
 * - S25 : ouvert à la réception du dépôt, affecté à la juridiction compétente (ressort de l'agent) ;
 * - S26 : un magistrat de ce ressort ouvre l'examen (statut "En examen") ;
 * - S30 : il le clôture avec sa conclusion ; le dossier n'est plus modifiable ensuite.
 * ABAC : un magistrat n'atteint que les dossiers de son ressort ; les autres répondent 404.
 * Chaque changement de statut est historisé (qui, quand) ; les accès sont journalisés par dop-commons (S67).
 */
@Service
public class DossierService {
    static final String SYSTEME = "systeme";
    private static final Logger log = LoggerFactory.getLogger(DossierService.class);

    private final DossierRepository dossiers;
    private final EtapeDossierRepository etapes;
    private final Clock clock;
    private final int taillePageMax;

    public DossierService(DossierRepository dossiers, EtapeDossierRepository etapes, Clock clock,
                          @Value("${dop.workflow.taille-page-max:100}") int taillePageMax) {
        this.dossiers = dossiers;
        this.etapes = etapes;
        this.clock = clock;
        this.taillePageMax = taillePageMax;
    }

    /** S25 - Ouverture à la réception du dépôt. Idempotente : une annonce reçue deux fois est sans effet. */
    @Transactional
    public Dossier ouvrir(DepotDeclaration depot) {
        Optional<Dossier> existant = dossiers.findByDeclarationId(depot.declarationId());
        if (existant.isPresent()) {
            log.info("Dépôt {} déjà reçu : dossier {} inchangé", depot.numeroDepot(), existant.get().getId());
            return existant.get();
        }
        Instant maintenant = clock.instant();
        Dossier d = dossiers.saveAndFlush(new Dossier(depot.declarationId(), depot.numeroDepot(), depot.declarantEmail(),
            depot.type(), depot.anneeReference(), depot.soumiseLe(), depot.categorieAssujetti(), depot.ressort(), maintenant));
        historiser(d, null, SYSTEME, maintenant,
            "Dossier ouvert à la réception du dépôt " + depot.numeroDepot() + ", affecté à : " + depot.ressort().libelle());
        log.info("Dossier {} ouvert pour le dépôt {} ({})", d.getId(), depot.numeroDepot(), depot.ressort());
        return d;
    }

    /** Dossiers du ressort du magistrat, du plus récent au plus ancien, filtrables par statut. */
    @Transactional(readOnly = true)
    public PageDossiers lister(Magistrat m, StatutDossier statut, int page, int taille) {
        Ressort ressort = ressortDe(m);
        if (page < 0) throw new ParametreInvalideException("page", "doit être positive ou nulle");
        if (taille < 1 || taille > taillePageMax)
            throw new ParametreInvalideException("taille", "doit être comprise entre 1 et " + taillePageMax);
        PageRequest demande = PageRequest.of(page, taille, Sort.by(Sort.Order.desc("ouvertLe"), Sort.Order.desc("id")));
        Page<Dossier> resultat = statut == null
            ? dossiers.findByRessort(ressort, demande)
            : dossiers.findByRessortAndStatut(ressort, statut, demande);
        return new PageDossiers(resultat.map(DossierResume::from).getContent(), page, taille, resultat.getTotalElements());
    }

    @Transactional(readOnly = true)
    public DossierResponse consulter(Magistrat m, Long id) {
        return DossierResponse.from(dossierDuRessort(m, id));
    }

    @Transactional(readOnly = true)
    public List<EtapeResponse> historique(Magistrat m, Long id) {
        Dossier d = dossierDuRessort(m, id);
        return etapes.findByDossierIdOrderBySurvenueLeAscIdAsc(d.getId()).stream().map(EtapeResponse::from).toList();
    }

    /** S26 - Ouverture de l'examen : "Ouvert" -> "En examen". La déclaration se lit dans declaration-service. */
    @Transactional
    public DossierResponse commencerExamen(Magistrat m, Long id) {
        Dossier d = dossierModifiable(m, id);
        if (d.getStatut() != StatutDossier.OUVERT)
            throw new TransitionInterditeException(d.getStatut(), "L'examen de ce dossier a déjà commencé");
        Instant maintenant = clock.instant();
        d.commencerExamen(m.email(), maintenant);
        historiser(d, StatutDossier.OUVERT, m.email(), maintenant, "Examen ouvert");
        return DossierResponse.from(dossiers.saveAndFlush(d));
    }

    /** S30 - Clôture d'un dossier en examen, avec la conclusion du magistrat (chiffrée au repos). */
    @Transactional
    public DossierResponse cloturer(Magistrat m, Long id, String motif) {
        Dossier d = dossierModifiable(m, id);
        if (d.getStatut() != StatutDossier.EN_EXAMEN)
            throw new TransitionInterditeException(d.getStatut(), "Seul un dossier en examen peut être clôturé");
        Instant maintenant = clock.instant();
        StatutDossier ancien = d.getStatut();
        d.cloturer(m.email(), motif.trim(), maintenant);
        historiser(d, ancien, m.email(), maintenant, "Dossier clôturé");
        return DossierResponse.from(dossiers.saveAndFlush(d));
    }

    private Dossier dossierDuRessort(Magistrat m, Long id) {
        return dossiers.findByIdAndRessort(id, ressortDe(m)).orElseThrow(DossierIntrouvableException::new);
    }

    /** Dossier du ressort, encore modifiable : un dossier clôturé refuse toute action (409). */
    private Dossier dossierModifiable(Magistrat m, Long id) {
        Dossier d = dossierDuRessort(m, id);
        if (d.getStatut().definitif()) throw TransitionInterditeException.dossierDefinitif(d.getStatut());
        return d;
    }

    private static Ressort ressortDe(Magistrat m) {
        if (m.ressort() == null) throw new RessortManquantException();
        return m.ressort();
    }

    private void historiser(Dossier d, StatutDossier ancien, String acteur, Instant quand, String libelle) {
        etapes.save(new EtapeDossier(d, ancien, d.getStatut(), acteur, quand, libelle));
    }
}
