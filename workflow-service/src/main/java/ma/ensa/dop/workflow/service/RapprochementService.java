package ma.ensa.dop.workflow.service;

import ma.ensa.dop.workflow.dto.RapprochementEnregistre;
import ma.ensa.dop.workflow.dto.RapprochementRecu;
import ma.ensa.dop.workflow.dto.RapprochementResponse;
import ma.ensa.dop.workflow.entity.DecisionEcart;
import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.FacteurRisque;
import ma.ensa.dop.workflow.entity.Ecart;
import ma.ensa.dop.workflow.entity.FacteurDuScore;
import ma.ensa.dop.workflow.entity.Rapprochement;
import ma.ensa.dop.workflow.entity.SourceAdministration;
import ma.ensa.dop.workflow.entity.StatutDossier;
import ma.ensa.dop.workflow.entity.StatutEcart;
import ma.ensa.dop.workflow.exception.EcartIntrouvableException;
import ma.ensa.dop.workflow.exception.ParametreInvalideException;
import ma.ensa.dop.workflow.exception.TransitionInterditeException;
import ma.ensa.dop.workflow.repository.DecisionEcartRepository;
import ma.ensa.dop.workflow.repository.DossierRepository;
import ma.ensa.dop.workflow.repository.EcartRepository;
import ma.ensa.dop.workflow.repository.RapprochementRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * S31 à S33 - Rapprochement des déclarations avec les administrations, côté dossiers de suivi :
 * - S31 : reconciliation-service envoie le résultat (POST /interne/rapprochements, compte de service) ; il est rangé
 *   par déclaration, avec ses écarts (références et détails chiffrés au repos) ;
 * - S32 : rattaché au dossier, il prévient les magistrats du ressort s'il y a des écarts ; le magistrat en lit le détail ;
 * - S33 : le magistrat qualifie chaque écart (faux positif, par exemple une homonymie, ou confirmé), avec son motif ;
 *   chaque décision est gardée (qui, quand, quoi, pourquoi) et ajoutée à l'historique du dossier, sans le motif ;
 * - S34 à S36 : le score de risque de la déclaration et ses facteurs principaux arrivent avec le résultat.
 * ABAC : comme le dossier, le rapprochement n'est visible que des magistrats de son ressort (404 sinon).
 */
@Service
public class RapprochementService {
    private static final Logger log = LoggerFactory.getLogger(RapprochementService.class);

    private final RapprochementRepository rapprochements;
    private final EcartRepository ecarts;
    private final DecisionEcartRepository decisions;
    private final DossierRepository dossiers;
    private final DossierService cycle;
    private final RapprochementsDossiers lien;
    private final Clock clock;

    public RapprochementService(RapprochementRepository rapprochements, EcartRepository ecarts,
                                DecisionEcartRepository decisions, DossierRepository dossiers, DossierService cycle,
                                RapprochementsDossiers lien, Clock clock) {
        this.rapprochements = rapprochements;
        this.ecarts = ecarts;
        this.decisions = decisions;
        this.dossiers = dossiers;
        this.cycle = cycle;
        this.lien = lien;
        this.clock = clock;
    }

    /**
     * S31 - Résultat reçu de reconciliation-service. Idempotent : un résultat déjà reçu pour la même déclaration est
     * laissé tel quel (le service rejoue son envoi quand la réponse s'est perdue).
     */
    @Transactional
    public RapprochementEnregistre enregistrer(RapprochementRecu recu) {
        Optional<Rapprochement> existant = rapprochements.findByDeclarationId(recu.declarationId());
        if (existant.isPresent()) {
            Rapprochement r = existant.get();
            log.info("Rapprochement du dépôt {} déjà reçu : inchangé", r.getNumeroDepot());
            return new RapprochementEnregistre(r.getId(), r.getDeclarationId(), (int) ecarts.countByRapprochementId(r.getId()),
                true, dossiers.findByDeclarationId(r.getDeclarationId()).map(Dossier::getId).orElse(null));
        }
        Set<SourceAdministration> sources = new LinkedHashSet<>(recu.sources());
        for (RapprochementRecu.EcartRecu e : recu.ecarts())
            if (!sources.contains(e.source()))
                throw new ParametreInvalideException("ecarts", "écart attribué à une administration non interrogée (" + e.source() + ")");

        if (recu.risque() != null) {
            Set<FacteurRisque> codes = new LinkedHashSet<>();
            for (RapprochementRecu.FacteurRecu f : recu.risque().facteurs())
                if (!codes.add(f.code()))
                    throw new ParametreInvalideException("risque", "facteur cité deux fois (" + f.code() + ")");
        }

        Rapprochement nouveau = new Rapprochement(recu.declarationId(), recu.numeroDepot(), recu.ressort(),
            List.copyOf(sources), clock.instant());
        if (recu.risque() != null)
            nouveau.noterRisque(recu.risque().score(), recu.risque().niveau(), recu.risque().facteurs().stream()
                .map(f -> new FacteurDuScore(f.code(), f.valeur(), f.part())).toList(), recu.risque().modele());
        Rapprochement r = rapprochements.saveAndFlush(nouveau);
        ecarts.saveAll(recu.ecarts().stream().map(e -> new Ecart(r, e.source(), e.type(), e.correspondance(),
            e.reference().trim(), e.detail().trim())).toList());
        Optional<Dossier> dossier = dossiers.findByDeclarationId(r.getDeclarationId());
        dossier.ifPresent(d -> lien.rattacher(r, d));
        log.info("Rapprochement du dépôt {} reçu : {} écart(s), dossier {}", r.getNumeroDepot(), recu.ecarts().size(),
            dossier.map(d -> String.valueOf(d.getId())).orElse("pas encore ouvert"));
        return new RapprochementEnregistre(r.getId(), r.getDeclarationId(), recu.ecarts().size(), false,
            dossier.map(Dossier::getId).orElse(null));
    }

    /** S32 - Rapprochement d'un dossier du ressort du magistrat ("en attente" tant que le résultat n'est pas reçu). */
    @Transactional(readOnly = true)
    public RapprochementResponse consulter(Magistrat m, Long dossierId) {
        Dossier d = cycle.dossierDuRessort(m, dossierId);
        return rapprochements.findByDeclarationId(d.getDeclarationId()).map(this::vue)
            .orElseGet(RapprochementResponse::enAttente);
    }

    /**
     * S33 - Le magistrat qualifie un écart : faux positif ou confirmé, avec son motif (chiffré au repos). Possible une
     * fois l'examen ouvert et tant que le dossier n'est pas définitif ; une décision peut être revue, l'historique les
     * garde toutes. Deux magistrats au même moment : le second reçoit 409 (verrou optimiste de l'écart et du dossier).
     */
    @Transactional
    public RapprochementResponse qualifier(Magistrat m, Long dossierId, Long ecartId, StatutEcart decision, String motif) {
        Dossier d = cycle.dossierModifiable(m, dossierId);
        if (!decision.estUneDecision())
            throw new ParametreInvalideException("decision", "FAUX_POSITIF ou CONFIRME attendu");
        if (d.getStatut() == StatutDossier.OUVERT)
            throw new TransitionInterditeException(d.getStatut(), "Ouvrir l'examen du dossier avant de qualifier un écart");
        Rapprochement r = rapprochements.findByDeclarationId(d.getDeclarationId()).orElseThrow(EcartIntrouvableException::new);
        Ecart e = ecarts.findByIdAndRapprochementId(ecartId, r.getId()).orElseThrow(EcartIntrouvableException::new);

        Instant maintenant = clock.instant();
        e.qualifier(decision, m.email(), maintenant);
        decisions.save(new DecisionEcart(e, decision, motif.trim(), m.email(), maintenant));
        d.marquerModifie(maintenant);
        cycle.historiser(d, d.getStatut(), m.email(), maintenant, "Écart n° " + e.getId() + " (" + e.getType().libelle()
            + ", " + e.getSource().name() + ") : " + decision.libelle().toLowerCase(Locale.ROOT));
        ecarts.saveAndFlush(e);
        dossiers.saveAndFlush(d);
        return vue(r);
    }

    private RapprochementResponse vue(Rapprochement r) {
        List<Ecart> liste = ecarts.findByRapprochementIdOrderByIdAsc(r.getId());
        Map<Long, List<DecisionEcart>> historique = liste.isEmpty() ? Map.of()
            : decisions.findByEcartIdInOrderByDecideLeAscIdAsc(liste.stream().map(Ecart::getId).toList()).stream()
                .collect(Collectors.groupingBy(x -> x.getEcart().getId()));
        return RapprochementResponse.from(r, liste, historique);
    }
}
