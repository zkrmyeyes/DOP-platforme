package ma.ensa.dop.workflow.entity;

/**
 * S36 - Indicateurs qui peuvent expliquer un score de risque (mêmes codes que scoring-service). Un code inconnu est
 * refusé à la réception : l'interface n'affiche que des libellés connus.
 */
public enum FacteurRisque {
    ECARTS_IMMOBILIERS("Titres fonciers connus de l'ANCFCC et absents de la déclaration"),
    ECARTS_VEHICULES("Véhicules connus de la NARSA et absents de la déclaration"),
    ECARTS_REVENUS("Revenus déclarés inférieurs à ceux connus de la DGI"),
    ECARTS_PAR_NOM("Écarts rattachés par le seul nom (homonymie possible)"),
    PATRIMOINE_SUR_REVENUS("Patrimoine élevé au regard des revenus déclarés"),
    PROGRESSION_PATRIMOINE("Hausse du patrimoine que les revenus de la période n'expliquent pas"),
    DEPOT_HORS_DELAI("Déclaration déposée après l'échéance");

    private final String libelle;

    FacteurRisque(String libelle) { this.libelle = libelle; }

    public String libelle() { return libelle; }
}
