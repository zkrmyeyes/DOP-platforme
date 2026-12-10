package ma.ensa.dop.document.client;

import java.time.Instant;

/** Ce que document-service a besoin de savoir d'une déclaration (lu dans declaration-service). */
public record DeclarationResume(Long id, String type, String statut, Integer anneeReference,
                                Instant soumiseLe, String numeroDepot) {
    public boolean estBrouillon() { return "BROUILLON".equals(statut); }
    public boolean estSoumise() { return "SOUMISE".equals(statut); }
}
