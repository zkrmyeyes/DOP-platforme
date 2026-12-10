package ma.ensa.dop.declaration.event;

import java.time.Instant;

/**
 * S19 - Publié (dans l'application) quand une déclaration est déposée.
 * Les écouteurs l'exploitent après validation de la transaction : dossier de suivi (S25),
 * notification de confirmation (S38), journal d'audit (S67)...
 * Ne contient aucun contenu métier de la déclaration (identifiants techniques uniquement).
 * ressort (S25) : juridiction à laquelle workflow-service affecte le dossier de suivi.
 */
public record DeclarationSoumiseEvent(Long declarationId, String numeroDepot, String declarantEmail,
                                      String type, Integer anneeReference, Instant soumiseLe,
                                      String categorieAssujetti, String ressort) {}
