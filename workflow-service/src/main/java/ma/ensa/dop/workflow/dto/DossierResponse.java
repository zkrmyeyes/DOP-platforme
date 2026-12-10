package ma.ensa.dop.workflow.dto;

import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.StatutDossier;

import java.time.Instant;
import java.util.List;

/**
 * Détail d'un dossier pour le magistrat de son ressort, avec ses observations et les réponses (S27, S28),
 * les mises en demeure (S29) et la transmission au parquet (S72).
 * La déclaration elle-même se lit dans declaration-service :
 * GET /declarations/examen/{declarationId} (même contrôle de ressort).
 */
public record DossierResponse(
    Long id, Long declarationId, String numeroDepot, String typeDeclaration, Integer anneeReference,
    String declarantEmail, String categorieAssujetti, Ressort ressort, String libelleRessort,
    StatutDossier statut, String libelleStatut, Instant soumiseLe, Instant ouvertLe,
    String examinateur, Instant examenDebuteLe,
    Instant clotureLe, String cloturePar, String motifCloture,
    Instant transmisLe, String transmisPar, String motifTransmission,
    Instant misAJourLe, Long version, List<ObservationResponse> observations) {

    public static DossierResponse from(Dossier d, List<ObservationResponse> observations) {
        return new DossierResponse(d.getId(), d.getDeclarationId(), d.getNumeroDepot(), d.getTypeDeclaration(),
            d.getAnneeReference(), d.getDeclarantEmail(), d.getCategorieAssujetti(), d.getRessort(),
            d.getRessort().libelle(), d.getStatut(), d.getStatut().libelle(), d.getSoumiseLe(), d.getOuvertLe(),
            d.getExaminateur(), d.getExamenDebuteLe(),
            d.getClotureLe(), d.getCloturePar(), d.getMotifCloture(),
            d.getTransmisLe(), d.getTransmisPar(), d.getMotifTransmission(),
            d.getMisAJourLe(), d.getVersion(), observations);
    }
}
