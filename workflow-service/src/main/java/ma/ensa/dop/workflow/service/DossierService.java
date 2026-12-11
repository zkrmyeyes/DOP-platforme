package ma.ensa.dop.workflow.service;

import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import ma.ensa.dop.commons.parametres.ParametresLegaux;
import ma.ensa.dop.workflow.config.ParametresLegauxConfig;
import ma.ensa.dop.workflow.amqp.DepotDeclaration;
import ma.ensa.dop.workflow.dto.DossierResponse;
import ma.ensa.dop.workflow.dto.DossierResume;
import ma.ensa.dop.workflow.dto.EtapeResponse;
import ma.ensa.dop.workflow.dto.ObservationResponse;
import ma.ensa.dop.workflow.dto.PageDossiers;
import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.EtapeDossier;
import ma.ensa.dop.workflow.entity.Observation;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.StatutDossier;
import ma.ensa.dop.workflow.exception.DossierIntrouvableException;
import ma.ensa.dop.workflow.exception.ParametreInvalideException;
import ma.ensa.dop.workflow.exception.RessortManquantException;
import ma.ensa.dop.workflow.exception.TransitionInterditeException;
import ma.ensa.dop.workflow.evenement.ObservationEmise;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.EtapeDossierRepository;
import ma.ensa.dop.workflow.repository.ObservationRepository;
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
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Cycle de vie d'un dossier de suivi.
 * - S25 : ouvert à la réception du dépôt, affecté à la juridiction compétente (ressort de l'agent) ;
 * - S26 : un magistrat de ce ressort ouvre l'examen (statut "En examen") ;
 * - S27 : il émet une observation, le délai de réponse (60 jours par défaut) court dès l'émission ;
 *   la réponse du déclarant (S28) est enregistrée par EspaceDeclarantService ;
 * - S29 : sans réponse à l'échéance, MiseEnDemeureService met le déclarant en demeure de régulariser ;
 * - S72 : la régularisation n'étant pas venue dans le délai, le magistrat transmet le dossier au parquet ;
 * - S30 : il le clôture avec sa conclusion ; le dossier n'est plus modifiable ensuite.
 * ABAC : un magistrat n'atteint que les dossiers de son ressort ; les autres répondent 404.
 * Chaque changement de statut est historisé (qui, quand) ; les accès sont journalisés par dop-commons (S67).
 */
@Service
public class DossierService {
    static final String SYSTEME = "systeme";
    /** S35 - Ordres de la liste des dossiers : par date de dépôt (par défaut) ou par score de risque. */
    public static final String TRI_DEPOT = "depot";
    public static final String TRI_RISQUE = "risque";
    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Logger log = LoggerFactory.getLogger(DossierService.class);

    private final DossierRepository dossiers;
    private final EtapeDossierRepository etapes;
    private final ObservationRepository observations;
    private final PublicateurEvenements publicateur;
    private final ParametresLegaux parametres;
    private final RapprochementsDossiers rapprochements;
    private final Clock clock;
    private final int taillePageMax;

    public DossierService(DossierRepository dossiers, EtapeDossierRepository etapes, ObservationRepository observations,
                          PublicateurEvenements publicateur, ParametresLegaux parametres,
                          RapprochementsDossiers rapprochements, Clock clock,
                          @Value("${dop.workflow.taille-page-max:100}") int taillePageMax) {
        this.dossiers = dossiers;
        this.etapes = etapes;
        this.observations = observations;
        this.publicateur = publicateur;
        this.parametres = parametres;
        this.rapprochements = rapprochements;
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
        rapprochements.apresOuverture(d);   // S32 : rapprochement reçu avant le dépôt
        log.info("Dossier {} ouvert pour le dépôt {} ({})", d.getId(), depot.numeroDepot(), depot.ressort());
        return d;
    }

    /**
     * Dossiers du ressort du magistrat, filtrables par statut, du plus récent au plus ancien (tri "depot", par défaut)
     * ou par score de risque décroissant (tri "risque", S35 : les dossiers encore sans score à la fin) ; avec, pour
     * chacun, le nombre d'écarts du rapprochement encore à examiner (S32) et le score de risque (S34), null tant que
     * le rapprochement n'est pas reçu.
     */
    @Transactional(readOnly = true)
    public PageDossiers lister(Magistrat m, StatutDossier statut, String tri, int page, int taille) {
        Ressort ressort = ressortDe(m);
        boolean parRisque = switch (tri == null ? TRI_DEPOT : tri) {
            case TRI_DEPOT -> false;
            case TRI_RISQUE -> true;
            default -> throw new ParametreInvalideException("tri", TRI_DEPOT + " ou " + TRI_RISQUE + " attendu");
        };
        if (page < 0) throw new ParametreInvalideException("page", "doit être positive ou nulle");
        if (taille < 1 || taille > taillePageMax)
            throw new ParametreInvalideException("taille", "doit être comprise entre 1 et " + taillePageMax);
        Page<Dossier> resultat;
        if (parRisque) {
            PageRequest demande = PageRequest.of(page, taille);
            resultat = statut == null ? dossiers.parRisque(ressort, demande) : dossiers.parRisque(ressort, statut, demande);
        } else {
            PageRequest demande = PageRequest.of(page, taille, Sort.by(Sort.Order.desc("ouvertLe"), Sort.Order.desc("id")));
            resultat = statut == null
                ? dossiers.findByRessort(ressort, demande)
                : dossiers.findByRessortAndStatut(ressort, statut, demande);
        }
        Map<Long, RapprochementsDossiers.Etat> etats = rapprochements.etats(
            resultat.getContent().stream().map(Dossier::getDeclarationId).toList());
        return new PageDossiers(resultat.getContent().stream().map(d -> {
                RapprochementsDossiers.Etat e = etats.get(d.getDeclarationId());
                return e == null ? DossierResume.from(d, null, null, null)
                    : DossierResume.from(d, e.aExaminer(), e.scoreRisque(), e.niveauRisque());
            }).toList(),
            page, taille, resultat.getTotalElements());
    }

    @Transactional(readOnly = true)
    public DossierResponse consulter(Magistrat m, Long id) {
        return detail(dossierDuRessort(m, id));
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
        return detail(dossiers.saveAndFlush(d));
    }

    /**
     * S27 - Observation sur un dossier en examen (ou après une réponse) : texte enregistré (chiffré), délai de
     * réponse déclenché (échéance = date d'émission + délai légal en vigueur, S73 ; heure du Maroc), déclarant
     * prévenu (S71). Une seule observation en attente à la fois.
     */
    @Transactional
    public DossierResponse observer(Magistrat m, Long id, String texte) {
        Dossier d = dossierModifiable(m, id);
        if (d.getStatut().attendReponse())
            throw new TransitionInterditeException(d.getStatut(), "Une observation attend déjà la réponse du déclarant");
        if (d.getStatut() != StatutDossier.EN_EXAMEN && d.getStatut() != StatutDossier.REPONSE_RECUE)
            throw new TransitionInterditeException(d.getStatut(), "Ouvrir l'examen du dossier avant d'émettre une observation");
        Instant maintenant = clock.instant();
        int delaiReponseJours = parametres.valeur(ParametresLegauxConfig.DELAI_REPONSE_OBSERVATION);
        LocalDate echeance = LocalDate.ofInstant(maintenant, clock.getZone()).plusDays(delaiReponseJours);
        Observation o = observations.save(new Observation(d, texte.trim(), m.email(), maintenant, delaiReponseJours, echeance));
        StatutDossier ancien = d.getStatut();
        d.attendreReponse(maintenant);
        historiser(d, ancien, m.email(), maintenant,
            "Observation émise, réponse attendue au plus tard le " + DATE.format(echeance));
        publicateur.publier(TopologieAmqp.CLE_OBSERVATION_EMISE, new ObservationEmise(d.getId(), d.getDeclarationId(),
            d.getNumeroDepot(), d.getDeclarantEmail(), o.getId(), maintenant, delaiReponseJours, echeance));
        return detail(dossiers.saveAndFlush(d));
    }

    /**
     * S30 - Clôture d'un dossier en examen, ou dont la dernière observation a reçu sa réponse, avec la conclusion
     * du magistrat (chiffrée au repos). Pas de clôture pendant qu'une réponse est attendue.
     */
    @Transactional
    public DossierResponse cloturer(Magistrat m, Long id, String motif) {
        Dossier d = dossierModifiable(m, id);
        if (d.getStatut() == StatutDossier.OBSERVATION_EMISE)
            throw new TransitionInterditeException(d.getStatut(),
                "Une observation attend la réponse du déclarant : le dossier ne peut pas être clôturé");
        if (d.getStatut() == StatutDossier.MISE_EN_DEMEURE)
            throw new TransitionInterditeException(d.getStatut(),
                "Dossier en mise en demeure : attendre la régularisation du déclarant ou le transmettre au parquet");
        if (d.getStatut() != StatutDossier.EN_EXAMEN && d.getStatut() != StatutDossier.REPONSE_RECUE)
            throw new TransitionInterditeException(d.getStatut(), "Seul un dossier en examen peut être clôturé");
        Instant maintenant = clock.instant();
        StatutDossier ancien = d.getStatut();
        d.cloturer(m.email(), motif.trim(), maintenant);
        historiser(d, ancien, m.email(), maintenant, "Dossier clôturé");
        return detail(dossiers.saveAndFlush(d));
    }

    /**
     * S72 - Transmission au parquet d'un dossier mis en demeure (S29) dont le délai de régularisation est écoulé
     * sans réponse du déclarant. Statut définitif ; la décision et son motif (chiffré au repos) sont historisés,
     * l'accès est tracé dans l'audit (action TRANSMISSION_PARQUET).
     */
    @Transactional
    public DossierResponse transmettreAuParquet(Magistrat m, Long id, String motif) {
        Dossier d = dossierModifiable(m, id);
        if (d.getStatut() != StatutDossier.MISE_EN_DEMEURE)
            throw new TransitionInterditeException(d.getStatut(),
                "Seul un dossier mis en demeure et resté sans régularisation peut être transmis au parquet");
        Observation miseEnDemeure = observations
            .findFirstByDossierIdAndRepondueLeIsNullAndMiseEnDemeureLeIsNotNullOrderByIdDesc(d.getId())
            .orElseThrow(() -> new TransitionInterditeException(d.getStatut(), "Aucune mise en demeure en cours sur ce dossier"));
        Instant maintenant = clock.instant();
        LocalDate limite = miseEnDemeure.getEcheanceRegularisation();
        if (!LocalDate.ofInstant(maintenant, clock.getZone()).isAfter(limite))
            throw new TransitionInterditeException(d.getStatut(), "Le déclarant peut régulariser jusqu'au "
                + DATE.format(limite) + " inclus : transmission au parquet possible à partir du " + DATE.format(limite.plusDays(1)));
        d.transmettreAuParquet(m.email(), motif.trim(), maintenant);
        historiser(d, StatutDossier.MISE_EN_DEMEURE, m.email(), maintenant,
            "Dossier transmis au parquet : aucune régularisation à l'issue de la mise en demeure");
        return detail(dossiers.saveAndFlush(d));
    }

    private DossierResponse detail(Dossier d) {
        return DossierResponse.from(d, observations.findByDossierIdOrderByEmiseLeAscIdAsc(d.getId()).stream()
            .map(ObservationResponse::from).toList());
    }

    Dossier dossierDuRessort(Magistrat m, Long id) {
        return dossiers.findByIdAndRessort(id, ressortDe(m)).orElseThrow(DossierIntrouvableException::new);
    }

    /** Dossier du ressort, encore modifiable : un dossier clôturé ou transmis au parquet refuse toute action (409). */
    Dossier dossierModifiable(Magistrat m, Long id) {
        Dossier d = dossierDuRessort(m, id);
        if (d.getStatut().definitif()) throw TransitionInterditeException.dossierDefinitif(d.getStatut());
        return d;
    }

    private static Ressort ressortDe(Magistrat m) {
        if (m.ressort() == null) throw new RessortManquantException();
        return m.ressort();
    }

    void historiser(Dossier d, StatutDossier ancien, String acteur, Instant quand, String libelle) {
        etapes.save(new EtapeDossier(d, ancien, d.getStatut(), acteur, quand, libelle));
    }
}
