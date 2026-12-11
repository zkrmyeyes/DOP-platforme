package ma.ensa.dop.reconciliation.connecteur;

import java.time.LocalDate;

/** S31 - Véhicule immatriculé connu de la NARSA (simulée) ; {@code cin} absent sur une carte grise ancienne. */
public record Vehicule(String immatriculation, String cin, String nom, String prenom, String marque, String modele,
                       LocalDate immatriculeLe) {}
