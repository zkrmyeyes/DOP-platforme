package ma.ensa.dop.declaration.dto;

import ma.ensa.dop.declaration.entity.CategorieRevenu;
import ma.ensa.dop.declaration.entity.Revenu;

import java.math.BigDecimal;
import java.time.Instant;

public record RevenuResponse(
    Long id, Integer annee, CategorieRevenu categorie, String source, BigDecimal montantAnnuel,
    Instant createdAt, Instant updatedAt) {

    public static RevenuResponse from(Revenu r) {
        return new RevenuResponse(r.getId(), r.getAnnee(), r.getCategorie(), r.getSource(), r.getMontantAnnuel(),
            r.getCreatedAt(), r.getUpdatedAt());
    }
}
