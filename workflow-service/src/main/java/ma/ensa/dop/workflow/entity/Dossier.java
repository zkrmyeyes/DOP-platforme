package ma.ensa.dop.workflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import ma.ensa.dop.workflow.crypto.TexteChiffreConverter;

import java.time.Instant;

/**
 * S25 - Dossier de suivi d'une déclaration déposée, ouvert automatiquement et affecté à la juridiction
 * compétente (ressort de l'agent, lu sur sa liste validée). Un seul dossier par déclaration.
 * Ne contient que les références du dépôt : le contenu de la déclaration reste dans declaration-service.
 */
@Entity
@Table(name = "dossiers",
    uniqueConstraints = @UniqueConstraint(name = "uk_dossier_declaration", columnNames = "declaration_id"),
    indexes = {
        @Index(name = "idx_dossier_ressort_statut", columnList = "ressort, statut"),
        @Index(name = "idx_dossier_declarant", columnList = "declarant_email")})
public class Dossier {
    /** Longueur maximale d'un motif (clôture, transmission au parquet) et colonne qui en contient le chiffré. */
    public static final int MOTIF_MAX = 1000;
    public static final int COLONNE_MOTIF = 5400;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "declaration_id", nullable = false, updatable = false)
    private Long declarationId;

    @Column(name = "numero_depot", nullable = false, updatable = false, length = 40)
    private String numeroDepot;

    @Column(name = "declarant_email", nullable = false, updatable = false, length = 254)
    private String declarantEmail;

    @Column(name = "type_declaration", nullable = false, updatable = false, length = 40)
    private String typeDeclaration;

    @Column(name = "annee_reference", nullable = false, updatable = false)
    private Integer anneeReference;

    @Column(name = "soumise_le", nullable = false, updatable = false)
    private Instant soumiseLe;

    @Column(name = "categorie_assujetti", updatable = false, length = 60)
    private String categorieAssujetti;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private Ressort ressort;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private StatutDossier statut;

    @Column(name = "ouvert_le", nullable = false, updatable = false)
    private Instant ouvertLe;

    @Column(name = "examinateur", length = 254)
    private String examinateur;                  // S26 : magistrat qui a ouvert l'examen

    @Column(name = "examen_debute_le")
    private Instant examenDebuteLe;

    @Column(name = "cloture_le")
    private Instant clotureLe;

    @Column(name = "cloture_par", length = 254)
    private String cloturePar;

    @Convert(converter = TexteChiffreConverter.class)
    @Column(name = "motif_cloture", length = COLONNE_MOTIF)
    private String motifCloture;                 // S30 : conclusion du magistrat, chiffrée au repos

    @Column(name = "transmis_le")
    private Instant transmisLe;                  // S72 : transmission au parquet

    @Column(name = "transmis_par", length = 254)
    private String transmisPar;

    @Convert(converter = TexteChiffreConverter.class)
    @Column(name = "motif_transmission", length = COLONNE_MOTIF)
    private String motifTransmission;

    @Column(name = "mis_a_jour_le", nullable = false)
    private Instant misAJourLe;

    @Version
    private Long version;                        // deux magistrats sur le même dossier : le second reçoit 409

    protected Dossier() { }

    public Dossier(Long declarationId, String numeroDepot, String declarantEmail, String typeDeclaration,
                   Integer anneeReference, Instant soumiseLe, String categorieAssujetti, Ressort ressort, Instant maintenant) {
        this.declarationId = declarationId;
        this.numeroDepot = numeroDepot;
        this.declarantEmail = declarantEmail;
        this.typeDeclaration = typeDeclaration;
        this.anneeReference = anneeReference;
        this.soumiseLe = soumiseLe;
        this.categorieAssujetti = categorieAssujetti;
        this.ressort = ressort;
        this.statut = StatutDossier.OUVERT;
        this.ouvertLe = maintenant;
        this.misAJourLe = maintenant;
    }

    /** S26 - Le magistrat ouvre l'examen. Les contrôles de transition sont faits par le service. */
    public void commencerExamen(String magistrat, Instant maintenant) {
        this.statut = StatutDossier.EN_EXAMEN;
        this.examinateur = magistrat;
        this.examenDebuteLe = maintenant;
        this.misAJourLe = maintenant;
    }

    /** S27 - Une observation attend la réponse du déclarant. */
    public void attendreReponse(Instant maintenant) {
        this.statut = StatutDossier.OBSERVATION_EMISE;
        this.misAJourLe = maintenant;
    }

    /** S28 - Le déclarant a répondu à l'observation en attente. */
    public void reponseRecue(Instant maintenant) {
        this.statut = StatutDossier.REPONSE_RECUE;
        this.misAJourLe = maintenant;
    }

    /** S29 - Aucune réponse dans le délai : mise en demeure (tâche planifiée). */
    public void mettreEnDemeure(Instant maintenant) {
        this.statut = StatutDossier.MISE_EN_DEMEURE;
        this.misAJourLe = maintenant;
    }

    /** S72 - Transmission au parquet après une mise en demeure restée sans régularisation (statut définitif). */
    public void transmettreAuParquet(String magistrat, String motif, Instant maintenant) {
        this.statut = StatutDossier.TRANSMIS_PARQUET;
        this.transmisPar = magistrat;
        this.motifTransmission = motif;
        this.transmisLe = maintenant;
        this.misAJourLe = maintenant;
    }

    /**
     * S33 - Un écart du rapprochement vient d'être qualifié : le dossier est modifié sans changer de statut (le verrou
     * optimiste écarte une qualification concurrente d'une clôture ou d'une transmission).
     */
    public void marquerModifie(Instant maintenant) {
        this.misAJourLe = maintenant;
    }

    /** S30 - Clôture : le dossier n'est plus modifiable ensuite. */
    public void cloturer(String magistrat, String motif, Instant maintenant) {
        this.statut = StatutDossier.CLOTURE;
        this.cloturePar = magistrat;
        this.motifCloture = motif;
        this.clotureLe = maintenant;
        this.misAJourLe = maintenant;
    }

    public Long getId() { return id; }
    public Long getDeclarationId() { return declarationId; }
    public String getNumeroDepot() { return numeroDepot; }
    public String getDeclarantEmail() { return declarantEmail; }
    public String getTypeDeclaration() { return typeDeclaration; }
    public Integer getAnneeReference() { return anneeReference; }
    public Instant getSoumiseLe() { return soumiseLe; }
    public String getCategorieAssujetti() { return categorieAssujetti; }
    public Ressort getRessort() { return ressort; }
    public StatutDossier getStatut() { return statut; }
    public Instant getOuvertLe() { return ouvertLe; }
    public String getExaminateur() { return examinateur; }
    public Instant getExamenDebuteLe() { return examenDebuteLe; }
    public Instant getClotureLe() { return clotureLe; }
    public String getCloturePar() { return cloturePar; }
    public String getMotifCloture() { return motifCloture; }
    public Instant getTransmisLe() { return transmisLe; }
    public String getTransmisPar() { return transmisPar; }
    public String getMotifTransmission() { return motifTransmission; }
    public Instant getMisAJourLe() { return misAJourLe; }
    public Long getVersion() { return version; }
}
