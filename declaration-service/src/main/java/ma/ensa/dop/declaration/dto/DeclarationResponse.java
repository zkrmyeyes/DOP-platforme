package ma.ensa.dop.declaration.dto;

import ma.ensa.dop.declaration.entity.Declaration;
import ma.ensa.dop.declaration.entity.StatutDeclaration;
import ma.ensa.dop.declaration.entity.TypeDeclaration;

import java.time.Instant;
import java.time.LocalDate;

public record DeclarationResponse(
    Long id, TypeDeclaration type, StatutDeclaration statut,
    Integer anneeReference, String observations,
    Instant createdAt, Instant derniereSauvegarde, Long version,
    Instant soumiseLe, String numeroDepot,
    LocalDate dateCessation, LocalDate echeanceDepot, Boolean horsDelai, Long preRemplieDepuis,
    String categorieAssujetti, String ressort) {

    public static DeclarationResponse from(Declaration d) {
        return new DeclarationResponse(d.getId(), d.getType(), d.getStatut(),
            d.getAnneeReference(), d.getObservations(),
            d.getCreatedAt(), d.getUpdatedAt(), d.getVersion(),
            d.getSoumiseLe(), d.getNumeroDepot(),
            d.getDateCessation(), d.getEcheanceDepot(), d.getHorsDelai(), d.getPreRemplieDepuis(),
            d.getCategorieAssujetti(), d.getRessort());
    }
}
