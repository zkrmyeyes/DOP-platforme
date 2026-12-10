package ma.ensa.dop.workflow.dto;

import ma.ensa.dop.workflow.entity.Observation;

import java.time.Instant;
import java.time.LocalDate;

/** S27/S28/S29 - Une observation, son éventuelle mise en demeure et sa réponse, vues par le magistrat. */
public record ObservationResponse(
    Long id, String texte, String auteur, Instant emiseLe, int delaiJours, LocalDate echeance,
    boolean enAttente, String reponse, Instant repondueLe, Boolean horsDelai,
    Instant miseEnDemeureLe, LocalDate echeanceRegularisation) {

    public static ObservationResponse from(Observation o) {
        return new ObservationResponse(o.getId(), o.getTexte(), o.getAuteur(), o.getEmiseLe(), o.getDelaiJours(),
            o.getEcheance(), o.enAttente(), o.getReponse(), o.getRepondueLe(), o.getHorsDelai(),
            o.getMiseEnDemeureLe(), o.getEcheanceRegularisation());
    }
}
