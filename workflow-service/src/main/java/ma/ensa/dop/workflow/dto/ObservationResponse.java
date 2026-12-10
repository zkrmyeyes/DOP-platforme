package ma.ensa.dop.workflow.dto;

import ma.ensa.dop.workflow.entity.Observation;

import java.time.Instant;
import java.time.LocalDate;

/** S27/S28 - Une observation et sa réponse, vues par le magistrat. */
public record ObservationResponse(
    Long id, String texte, String auteur, Instant emiseLe, int delaiJours, LocalDate echeance,
    boolean enAttente, String reponse, Instant repondueLe, Boolean horsDelai) {

    public static ObservationResponse from(Observation o) {
        return new ObservationResponse(o.getId(), o.getTexte(), o.getAuteur(), o.getEmiseLe(), o.getDelaiJours(),
            o.getEcheance(), o.enAttente(), o.getReponse(), o.getRepondueLe(), o.getHorsDelai());
    }
}
