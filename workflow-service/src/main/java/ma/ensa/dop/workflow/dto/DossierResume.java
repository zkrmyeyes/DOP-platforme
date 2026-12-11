package ma.ensa.dop.workflow.dto;

import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.NiveauRisque;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.StatutDossier;

import java.time.Instant;

/**
 * Ligne de la liste des dossiers d'un ressort (S25, S46), avec le nombre d'écarts du rapprochement encore à examiner
 * (S32) et le score de risque de la déclaration (S35) ; null tant que le rapprochement avec les administrations n'est
 * pas reçu.
 */
public record DossierResume(
    Long id, Long declarationId, String numeroDepot, String typeDeclaration, Integer anneeReference,
    String declarantEmail, String categorieAssujetti, Ressort ressort,
    StatutDossier statut, String libelleStatut, Instant soumiseLe, Instant ouvertLe, Integer ecartsAExaminer,
    Integer scoreRisque, NiveauRisque niveauRisque) {

    public static DossierResume from(Dossier d, Integer ecartsAExaminer, Integer scoreRisque, NiveauRisque niveauRisque) {
        return new DossierResume(d.getId(), d.getDeclarationId(), d.getNumeroDepot(), d.getTypeDeclaration(),
            d.getAnneeReference(), d.getDeclarantEmail(), d.getCategorieAssujetti(), d.getRessort(),
            d.getStatut(), d.getStatut().libelle(), d.getSoumiseLe(), d.getOuvertLe(), ecartsAExaminer,
            scoreRisque, niveauRisque);
    }
}
