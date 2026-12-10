package ma.ensa.dop.declaration.dto;

import java.util.List;

/**
 * S26 - Vue détaillée d'une déclaration déposée, pour le magistrat de la juridiction compétente :
 * l'en-tête (type, statut, dépôt, catégorie, ressort), le déclarant et toutes les sections.
 */
public record DeclarationExamenResponse(
    DeclarationResponse declaration,
    String declarantEmail,
    List<BienImmobilierResponse> biensImmobiliers,
    BiensMobiliersResponse biensMobiliers,
    RevenusResponse revenus,
    List<BeneficiaireResponse> beneficiaires) {}
