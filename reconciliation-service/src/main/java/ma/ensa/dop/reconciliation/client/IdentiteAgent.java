package ma.ensa.dop.reconciliation.client;

/** S31 - Identité de l'agent qui a déposé, lue dans assujettis-service (liste validée) : CIN, nom, prénom. */
public record IdentiteAgent(String cin, String nom, String prenom) {}
