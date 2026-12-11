package ma.ensa.dop.reconciliation.comparaison;

/**
 * S31/S33 - Comment l'administration a relié sa fiche à l'agent : par son CIN (sûr), ou par son seul nom quand la
 * fiche, ancienne, n'a pas de CIN (homonymie possible : le magistrat peut conclure au faux positif).
 */
public enum Correspondance {
    CIN,
    NOM
}
