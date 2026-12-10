package ma.ensa.dop.declaration.entity;

/** S17 - Nature d'un revenu perçu pendant l'année précédant la déclaration. */
public enum CategorieRevenu {
    TRAITEMENT_SALAIRE,          // traitement, salaire, primes et indemnités de la fonction
    PENSION_RETRAITE,            // pensions et rentes
    REVENU_FONCIER,              // loyers d'immeubles
    REVENU_CAPITAUX_MOBILIERS,   // dividendes, intérêts, plus-values sur titres
    ACTIVITE_PROFESSIONNELLE,    // activité libérale, commerciale ou agricole
    AUTRE
}
