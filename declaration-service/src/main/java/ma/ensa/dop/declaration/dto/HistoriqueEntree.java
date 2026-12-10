package ma.ensa.dop.declaration.dto;

import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.entity.StatutDeclaration;
import ma.ensa.dop.declaration.entity.TypeDeclaration;

import java.time.Instant;

/**
 * S21 - Une ligne de l'historique des déclarations de l'agent.
 * Aucune donnée patrimoniale ici (ni observations, ni montants) : seulement l'identification et le statut.
 * "date" = date de dépôt pour une déclaration soumise, date de création pour un brouillon ;
 * c'est elle qui ordonne la liste.
 */
public record HistoriqueEntree(
    Long id, TypeDeclaration type, StatutDeclaration statut, String libelleStatut,
    Integer anneeReference, String numeroDepot,
    Instant creeeLe, Instant soumiseLe, Instant date) {

    public static HistoriqueEntree from(Declaration d) {
        return new HistoriqueEntree(d.getId(), d.getType(), d.getStatut(), libelle(d.getStatut()),
            d.getAnneeReference(), d.getNumeroDepot(),
            d.getCreatedAt(), d.getSoumiseLe(), dateDe(d));
    }

    /** Date qui ordonne l'historique : le dépôt s'il a eu lieu, sinon la création du brouillon. */
    public static Instant dateDe(Declaration d) {
        return d.getSoumiseLe() != null ? d.getSoumiseLe() : d.getCreatedAt();
    }

    static String libelle(StatutDeclaration statut) {
        return switch (statut) {
            case BROUILLON -> "Brouillon";
            case SOUMISE -> "Soumise";
        };
    }
}
