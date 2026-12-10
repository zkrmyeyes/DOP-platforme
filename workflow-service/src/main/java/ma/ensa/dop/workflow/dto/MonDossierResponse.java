package ma.ensa.dop.workflow.dto;

import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.StatutDossier;

import java.time.Instant;
import java.util.List;

/**
 * S28 - Dossier de suivi vu par le déclarant : où en est le contrôle de sa déclaration et les observations
 * auxquelles répondre. Ni l'identité des magistrats, ni leurs conclusions internes.
 */
public record MonDossierResponse(
    Long id, Long declarationId, String numeroDepot, String typeDeclaration, Integer anneeReference,
    String juridiction, StatutDossier statut, String libelleStatut, Instant ouvertLe, Instant misAJourLe,
    List<ObservationDeclarant> observations) {

    public static MonDossierResponse from(Dossier d, List<ObservationDeclarant> observations) {
        return new MonDossierResponse(d.getId(), d.getDeclarationId(), d.getNumeroDepot(), d.getTypeDeclaration(),
            d.getAnneeReference(), d.getRessort().libelle(), d.getStatut(), d.getStatut().libelle(), d.getOuvertLe(),
            d.getMisAJourLe(), observations);
    }
}
