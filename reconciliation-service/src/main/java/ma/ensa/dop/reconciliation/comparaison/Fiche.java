package ma.ensa.dop.reconciliation.comparaison;

/** Une fiche d'une administration attribuée à l'agent, et la façon dont elle lui a été attribuée. */
public record Fiche<T>(T contenu, Correspondance correspondance) {}
