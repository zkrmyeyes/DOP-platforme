package ma.ensa.dop.reconciliation.connecteur;

import java.math.BigDecimal;

/** S31 - Revenus imposables d'une année connus de la DGI (simulée), toujours rattachés au CIN. */
public record RevenusFiscaux(String cin, int annee, BigDecimal revenusImposables, String origine) {}
