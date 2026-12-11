package ma.ensa.dop.workflow.entity;

/** S31 - Administration interrogée par reconciliation-service (connecteurs simulés, données de test). */
public enum SourceAdministration {
    DGI("Direction générale des impôts"),
    ANCFCC("Agence nationale de la conservation foncière"),
    NARSA("Agence nationale de la sécurité routière");

    private final String libelle;

    SourceAdministration(String libelle) { this.libelle = libelle; }

    public String libelle() { return libelle; }
}
