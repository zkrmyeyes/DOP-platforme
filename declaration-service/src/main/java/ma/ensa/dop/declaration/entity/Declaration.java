package ma.ensa.dop.declaration.entity;

import jakarta.persistence.*;
import ma.ensa.dop.declaration.crypto.TexteChiffreConverter;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Une déclaration de patrimoine d'un agent. S14 : on crée un BROUILLON que l'agent complète progressivement.
 * Les sections (biens immobiliers S15, mobiliers S16, revenus S17...) s'ajouteront à cette entité.
 */
@Entity
@Table(name = "declarations")
public class Declaration {
    private static final ZoneId FUSEAU = ZoneId.of("Africa/Casablanca");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "declarant_email", nullable = false, length = 254)
    private String declarantEmail;              // propriétaire = "sub" du JWT

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private TypeDeclaration type;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20)
    private StatutDeclaration statut;

    @Column(name = "annee_reference")
    private Integer anneeReference;             // facultatif tant que c'est un brouillon

    @Convert(converter = TexteChiffreConverter.class)   // S53 : chiffré AES-256-GCM au repos
    @Column(length = 11000)                      // 2000 caractères saisis max, chiffré + Base64 plus long
    private String observations;                // facultatif

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;                  // date de la dernière sauvegarde automatique

    @Version
    private Long version;                       // verrou optimiste : détecte deux onglets qui s'écrasent

    @Column(name = "soumise_le")
    private Instant soumiseLe;                  // S19 : date et heure de dépôt

    @Column(name = "numero_depot", unique = true, length = 30)
    private String numeroDepot;                 // S19 : numéro unique de dépôt (repris sur le récépissé, S24)

    @Column(name = "date_cessation")
    private LocalDate dateCessation;            // S66 : fin de fonctions (déclaration de cessation uniquement)

    @Column(name = "echeance_depot")
    private LocalDate echeanceDepot;            // S66 : date de cessation + 2 mois (loi 54-06), calculée

    @Column(name = "hors_delai")
    private Boolean horsDelai;                  // S66 : déposée après l'échéance ? (fixé au dépôt)

    @Column(name = "pre_remplie_depuis")
    private Long preRemplieDepuis;              // S66 : déclaration soumise reprise par ce renouvellement

    @Column(name = "categorie_assujetti", length = 40)
    private String categorieAssujetti;          // S69/S70 : catégorie de l'agent au dépôt (liste validée)

    @Column(length = 30)
    private String ressort;                     // S25 : juridiction compétente au dépôt (Cour des comptes ou CRC)

    // S37 : échéance pour laquelle le rappel est parti (cessation en brouillon). Écrite seulement par la mise à jour
    // conditionnelle de DeclarationRepository.noterRappel : ni la sauvegarde du déclarant ni le verrou optimiste
    // (@Version) ne la touchent, l'onglet ouvert du déclarant reste donc valide.
    @Column(name = "rappel_echeance", insertable = false, updatable = false)
    private LocalDate rappelEcheance;

    protected Declaration() {}                  // exigé par JPA

    public Declaration(String declarantEmail, TypeDeclaration type, Instant maintenant) {
        this.declarantEmail = declarantEmail;
        this.type = type;
        this.statut = StatutDeclaration.BROUILLON;
        this.createdAt = maintenant;
        this.updatedAt = maintenant;
    }

    /** Sauvegarde partielle : un champ à null signifie "inchangé". */
    public void sauvegarder(Integer anneeReference, String observations, Instant maintenant) {
        if (anneeReference != null) this.anneeReference = anneeReference;
        if (observations != null) this.observations = observations;
        this.updatedAt = maintenant;
    }

    /**
     * S19/S20 - Dépôt officiel : la déclaration passe à SOUMISE et devient définitivement non modifiable.
     * Le numéro de dépôt est unique ("DOP-2026-000042") car construit à partir de l'identifiant.
     */
    public void soumettre(Instant maintenant) {
        soumettre(maintenant, null, null);
    }

    /** S70/S25 - Dépôt par un agent d'une liste validée : sa catégorie et sa juridiction sont figées sur la déclaration. */
    public void soumettre(Instant maintenant, String categorieAssujetti, String ressort) {
        if (!estBrouillon()) throw new IllegalStateException("Déclaration déjà soumise");
        this.categorieAssujetti = categorieAssujetti;
        this.ressort = ressort;
        this.statut = StatutDeclaration.SOUMISE;
        this.soumiseLe = maintenant;
        this.updatedAt = maintenant;
        LocalDate jourDepot = LocalDate.ofInstant(maintenant, FUSEAU);
        this.numeroDepot = "DOP-%d-%06d".formatted(jourDepot.getYear(), id);
        // S66 : contrôle de l'échéance (cessation) ; le dépôt tardif reste accepté mais il est signalé.
        this.horsDelai = echeanceDepot != null && jourDepot.isAfter(echeanceDepot);
    }

    /** S66 - Déclaration de cessation : date de fin de fonctions et échéance de dépôt calculée. */
    public void definirCessation(LocalDate dateCessation, LocalDate echeanceDepot, Instant maintenant) {
        if (type != TypeDeclaration.CESSATION) throw new IllegalStateException("Réservé à une déclaration de cessation");
        this.dateCessation = dateCessation;
        this.echeanceDepot = echeanceDepot;
        this.updatedAt = maintenant;
    }

    /** S66 - Ce renouvellement reprend le contenu de la déclaration soumise indiquée. */
    public void marquerPreRemplieDepuis(Long declarationSource) { this.preRemplieDepuis = declarationSource; }

    public boolean estBrouillon() { return statut == StatutDeclaration.BROUILLON; }

    public Long getId() { return id; }
    public String getDeclarantEmail() { return declarantEmail; }
    public TypeDeclaration getType() { return type; }
    public StatutDeclaration getStatut() { return statut; }
    public Integer getAnneeReference() { return anneeReference; }
    public String getObservations() { return observations; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
    public Instant getSoumiseLe() { return soumiseLe; }
    public String getNumeroDepot() { return numeroDepot; }
    public String getCategorieAssujetti() { return categorieAssujetti; }
    public String getRessort() { return ressort; }
    public LocalDate getDateCessation() { return dateCessation; }
    public LocalDate getEcheanceDepot() { return echeanceDepot; }
    public Boolean getHorsDelai() { return horsDelai; }
    public Long getPreRemplieDepuis() { return preRemplieDepuis; }
    public LocalDate getRappelEcheance() { return rappelEcheance; }
}
