package ma.ensa.dop.reconciliation.client;

import ma.ensa.dop.reconciliation.comparaison.Administration;
import ma.ensa.dop.reconciliation.comparaison.Ecart;
import ma.ensa.dop.reconciliation.risque.Risque;

import java.util.List;

/**
 * S31 - Résultat envoyé à workflow-service (POST /interne/rapprochements) : sources interrogées et écarts trouvés ;
 * S34 à S36 : score de risque de la déclaration et ses facteurs principaux.
 */
public record ResultatRapprochement(Long declarationId, String numeroDepot, String ressort,
                                    List<Administration> sources, List<Ecart> ecarts, Risque risque) {}
