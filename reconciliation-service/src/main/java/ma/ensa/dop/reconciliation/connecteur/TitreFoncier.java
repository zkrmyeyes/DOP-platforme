package ma.ensa.dop.reconciliation.connecteur;

import java.math.BigDecimal;
import java.time.LocalDate;

/** S31 - Titre foncier connu de l'ANCFCC (simulée) ; {@code cin} absent sur une fiche ancienne. */
public record TitreFoncier(String numero, String cin, String nom, String prenom, String nature, String commune,
                           BigDecimal superficie, LocalDate acquisLe) {}
