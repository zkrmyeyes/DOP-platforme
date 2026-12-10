package ma.ensa.dop.declaration.dto;

import ma.ensa.dop.declaration.entity.Beneficiaire;
import ma.ensa.dop.declaration.entity.LienParente;

import java.time.Instant;
import java.time.LocalDate;

public record BeneficiaireResponse(
    Long id, LienParente lienParente, String nom, String prenom, LocalDate dateNaissance,
    Instant createdAt, Instant updatedAt) {

    public static BeneficiaireResponse from(Beneficiaire b) {
        return new BeneficiaireResponse(b.getId(), b.getLienParente(), b.getNom(), b.getPrenom(), b.getDateNaissance(),
            b.getCreatedAt(), b.getUpdatedAt());
    }
}
