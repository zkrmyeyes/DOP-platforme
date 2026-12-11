package ma.ensa.dop.workflow.entity;

import java.math.BigDecimal;

/**
 * S36 - Un facteur principal d'un score de risque : l'indicateur, sa valeur pour la déclaration (nombre d'écarts,
 * années de revenus, 1 pour un dépôt hors délai) et sa part de la hausse du risque, en %.
 */
public record FacteurDuScore(FacteurRisque code, BigDecimal valeur, int part) {}
