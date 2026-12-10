package ma.ensa.dop.declaration.dto;

import ma.ensa.dop.declaration.entity.BienMobilier;
import ma.ensa.dop.declaration.entity.CategorieBienMobilier;

import java.math.BigDecimal;
import java.time.Instant;

public record BienMobilierResponse(
    Long id, CategorieBienMobilier categorie, String designation, BigDecimal valeurEstimee,
    Instant createdAt, Instant updatedAt) {

    public static BienMobilierResponse from(BienMobilier b) {
        return new BienMobilierResponse(b.getId(), b.getCategorie(), b.getDesignation(), b.getValeurEstimee(),
            b.getCreatedAt(), b.getUpdatedAt());
    }
}
