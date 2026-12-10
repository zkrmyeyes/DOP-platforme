package ma.ensa.dop.workflow.dto;

import ma.ensa.dop.workflow.entity.EtapeDossier;
import ma.ensa.dop.workflow.entity.StatutDossier;

import java.time.Instant;

/** Une étape de l'historique d'un dossier. */
public record EtapeResponse(StatutDossier ancienStatut, StatutDossier nouveauStatut, String acteur,
                            Instant survenueLe, String libelle) {
    public static EtapeResponse from(EtapeDossier e) {
        return new EtapeResponse(e.getAncienStatut(), e.getNouveauStatut(), e.getActeur(), e.getSurvenueLe(), e.getLibelle());
    }
}
