package ma.ensa.dop.workflow.dto;

import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.StatutDossier;

import java.time.Instant;

/**
 * Ligne de la liste des dossiers d'un ressort (S25, S46), avec le nombre d'écarts du rapprochement encore à examiner
 * (S32 ; null tant que le rapprochement avec les administrations n'est pas reçu).
 */
public record DossierResume(
    Long id, Long declarationId, String numeroDepot, String typeDeclaration, Integer anneeReference,
    String declarantEmail, String categorieAssujetti, Ressort ressort,
    StatutDossier statut, String libelleStatut, Instant soumiseLe, Instant ouvertLe, Integer ecartsAExaminer) {

    public static DossierResume from(Dossier d, Integer ecartsAExaminer) {
        return new DossierResume(d.getId(), d.getDeclarationId(), d.getNumeroDepot(), d.getTypeDeclaration(),
            d.getAnneeReference(), d.getDeclarantEmail(), d.getCategorieAssujetti(), d.getRessort(),
            d.getStatut(), d.getStatut().libelle(), d.getSoumiseLe(), d.getOuvertLe(), ecartsAExaminer);
    }
}
