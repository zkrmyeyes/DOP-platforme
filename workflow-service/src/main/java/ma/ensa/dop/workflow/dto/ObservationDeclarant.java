package ma.ensa.dop.workflow.dto;

import ma.ensa.dop.workflow.entity.Observation;

import java.time.Instant;
import java.time.LocalDate;

/** S28 - Une observation vue par le déclarant : le texte, l'échéance et sa réponse, sans l'identité du magistrat. */
public record ObservationDeclarant(
    Long id, String texte, Instant emiseLe, int delaiJours, LocalDate echeance,
    boolean enAttente, String reponse, Instant repondueLe, Boolean horsDelai) {

    public static ObservationDeclarant from(Observation o) {
        return new ObservationDeclarant(o.getId(), o.getTexte(), o.getEmiseLe(), o.getDelaiJours(), o.getEcheance(),
            o.enAttente(), o.getReponse(), o.getRepondueLe(), o.getHorsDelai());
    }
}
