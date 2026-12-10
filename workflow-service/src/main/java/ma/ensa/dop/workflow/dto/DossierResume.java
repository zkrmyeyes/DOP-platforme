package ma.ensa.dop.workflow.dto;

import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.StatutDossier;

import java.time.Instant;

/** Ligne de la liste des dossiers d'un ressort (S25, S46). */
public record DossierResume(
    Long id, Long declarationId, String numeroDepot, String typeDeclaration, Integer anneeReference,
    String declarantEmail, String categorieAssujetti, Ressort ressort,
    StatutDossier statut, String libelleStatut, Instant soumiseLe, Instant ouvertLe) {

    public static DossierResume from(Dossier d) {
        return new DossierResume(d.getId(), d.getDeclarationId(), d.getNumeroDepot(), d.getTypeDeclaration(),
            d.getAnneeReference(), d.getDeclarantEmail(), d.getCategorieAssujetti(), d.getRessort(),
            d.getStatut(), d.getStatut().libelle(), d.getSoumiseLe(), d.getOuvertLe());
    }
}
