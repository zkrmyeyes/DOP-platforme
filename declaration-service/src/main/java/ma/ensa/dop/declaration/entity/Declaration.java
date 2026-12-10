package ma.ensa.dop.declaration.entity;

import jakarta.persistence.*;
import ma.ensa.dop.declaration.crypto.TexteChiffreConverter;

import java.time.Instant;

/**
 * Une déclaration de patrimoine d'un agent. S14 : on crée un BROUILLON que l'agent complète progressivement.
 * Les sections (biens immobiliers S15, mobiliers S16, revenus S17...) s'ajouteront à cette entité.
 */
@Entity
@Table(name = "declarations")
public class Declaration {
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
        if (!estBrouillon()) throw new IllegalStateException("Déclaration déjà soumise");
        this.statut = StatutDeclaration.SOUMISE;
        this.soumiseLe = maintenant;
        this.updatedAt = maintenant;
        int annee = java.time.LocalDate.ofInstant(maintenant, java.time.ZoneId.of("Africa/Casablanca")).getYear();
        this.numeroDepot = "DOP-%d-%06d".formatted(annee, id);
    }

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
}
