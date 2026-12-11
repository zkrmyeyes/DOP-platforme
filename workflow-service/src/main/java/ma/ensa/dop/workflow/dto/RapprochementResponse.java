package ma.ensa.dop.workflow.dto;

import ma.ensa.dop.workflow.entity.Correspondance;
import ma.ensa.dop.workflow.entity.DecisionEcart;
import ma.ensa.dop.workflow.entity.Ecart;
import ma.ensa.dop.workflow.entity.FacteurDuScore;
import ma.ensa.dop.workflow.entity.FacteurRisque;
import ma.ensa.dop.workflow.entity.NiveauRisque;
import ma.ensa.dop.workflow.entity.Rapprochement;
import ma.ensa.dop.workflow.entity.SourceAdministration;
import ma.ensa.dop.workflow.entity.StatutEcart;
import ma.ensa.dop.workflow.entity.TypeEcart;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * S31/S32/S33 - Rapprochement d'un dossier vu par le magistrat de son ressort : sources interrogées, écarts avec leur
 * détail, leur qualification et l'historique des décisions. {@code effectue} est faux tant que reconciliation-service
 * n'a pas répondu (sources et écarts vides).
 * S34/S36 - {@code risque} : score de risque de la déclaration et ses facteurs principaux (null sans score).
 */
public record RapprochementResponse(
    boolean effectue, Instant effectueLe, List<Source> sources, int nombreEcarts, int aExaminer, List<EcartResponse> ecarts,
    RisqueResponse risque) {

    /** S34/S36 - Score de 0 à 100, son niveau, ses facteurs principaux (du plus fort au plus faible), le modèle. */
    public record RisqueResponse(int score, NiveauRisque niveau, String libelleNiveau, List<FacteurResponse> facteurs,
                                 String modele) {
        static RisqueResponse from(Rapprochement r) {
            if (r.getScoreRisque() == null || r.getNiveauRisque() == null) return null;
            return new RisqueResponse(r.getScoreRisque(), r.getNiveauRisque(), r.getNiveauRisque().libelle(),
                r.getFacteursRisque().stream().map(FacteurResponse::from).toList(), r.getModeleRisque());
        }
    }

    /** S36 - Un facteur : indicateur (code et libellé), sa valeur pour la déclaration, sa part de la hausse en %. */
    public record FacteurResponse(FacteurRisque code, String libelle, BigDecimal valeur, int part) {
        static FacteurResponse from(FacteurDuScore f) {
            return new FacteurResponse(f.code(), f.code().libelle(), f.valeur(), f.part());
        }
    }

    public record Source(SourceAdministration code, String libelle) {
        static Source from(SourceAdministration s) { return new Source(s, s.libelle()); }
    }

    public record EcartResponse(
        Long id, SourceAdministration source, String libelleSource, TypeEcart type, String libelleType,
        Correspondance correspondance, String libelleCorrespondance, String reference, String detail,
        StatutEcart statut, String libelleStatut, Instant decideLe, String decidePar, List<DecisionResponse> decisions) {

        static EcartResponse from(Ecart e, List<DecisionResponse> decisions) {
            return new EcartResponse(e.getId(), e.getSource(), e.getSource().libelle(), e.getType(), e.getType().libelle(),
                e.getCorrespondance(), e.getCorrespondance().libelle(), e.getReference(), e.getDetail(),
                e.getStatut(), e.getStatut().libelle(), e.getDecideLe(), e.getDecidePar(), decisions);
        }
    }

    public record DecisionResponse(StatutEcart decision, String libelleDecision, String motif, String magistrat,
                                   Instant decideLe) {
        static DecisionResponse from(DecisionEcart d) {
            return new DecisionResponse(d.getDecision(), d.getDecision().libelle(), d.getMotif(), d.getMagistrat(),
                d.getDecideLe());
        }
    }

    public static RapprochementResponse enAttente() {
        return new RapprochementResponse(false, null, List.of(), 0, 0, List.of(), null);
    }

    /** {@code decisions} : historique de chaque écart, par identifiant d'écart. */
    public static RapprochementResponse from(Rapprochement r, List<Ecart> ecarts, Map<Long, List<DecisionEcart>> decisions) {
        List<EcartResponse> lignes = ecarts.stream().map(e -> EcartResponse.from(e,
            decisions.getOrDefault(e.getId(), List.of()).stream().map(DecisionResponse::from).toList())).toList();
        int aExaminer = (int) ecarts.stream().filter(e -> e.getStatut() == StatutEcart.A_EXAMINER).count();
        return new RapprochementResponse(true, r.getRecuLe(), r.getSources().stream().map(Source::from).toList(),
            ecarts.size(), aExaminer, lignes, RisqueResponse.from(r));
    }
}
