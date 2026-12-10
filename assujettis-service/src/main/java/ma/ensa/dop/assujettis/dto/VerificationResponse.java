package ma.ensa.dop.assujettis.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import ma.ensa.dop.assujettis.entity.Categorie;
import ma.ensa.dop.assujettis.entity.Ressort;
import ma.ensa.dop.assujettis.service.EcheanceCalculator;

import java.time.LocalDate;

/**
 * S12 - Réponse à "Est-ce que je dois déclarer ?". Les champs null sont omis du JSON.
 * S70 - depotAutorise : l'agent figure sur une liste VALIDÉE par l'autorité de tutelle (declaration-service
 * le vérifie avant tout dépôt). categorie / ressort : repris sur la déclaration déposée (S25).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record VerificationResponse(
    boolean assujetti,
    boolean accesFormulaire,
    boolean depotAutorise,
    String message,
    String formulaireUrl,
    LocalDate echeanceDeclaration,
    LocalDate echeanceRenouvellement,
    EcheanceCalculator.Statut statutEcheance,
    Categorie categorie,
    Ressort ressort) {}
