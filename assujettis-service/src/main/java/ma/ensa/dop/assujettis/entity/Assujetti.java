package ma.ensa.dop.assujettis.entity;

import jakarta.persistence.*;
import ma.ensa.dop.assujettis.service.EcheanceCalculator;

import java.time.Instant;
import java.time.LocalDate;

/** Un agent public soumis à l'obligation de déclaration (une ligne de la liste nominative). */
@Entity
@Table(name = "assujettis")
public class Assujetti {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 10)
    private String cin;                       // identifiant métier : un agent = un CIN

    @Column(nullable = false, length = 100) private String nom;
    @Column(nullable = false, length = 100) private String prenom;
    @Column(nullable = false, length = 254) private String email;      // sert au rapprochement avec le compte (S12)
    @Column(nullable = false, length = 150) private String fonction;
    @Column(nullable = false, length = 150) private String organisme;

    @Column(name = "date_entree_fonction", nullable = false)
    private LocalDate dateEntreeFonction;

    // --- S69 : catégorie (obligatoire, modifiable) ; S25/S70 : juridiction compétente ---
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private Categorie categorie;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Ressort ressort;

    @Column(name = "categorie_modifiee_le")
    private Instant categorieModifieeLe;

    @Column(name = "categorie_modifiee_par", length = 254)
    private String categorieModifieePar;

    // --- S13 : échéances calculées automatiquement ---
    @Column(name = "echeance_declaration", nullable = false)
    private LocalDate echeanceDeclaration;     // date d'entrée + 3 mois

    @Column(name = "echeance_renouvellement", nullable = false)
    private LocalDate echeanceRenouvellement;  // février, +3 ans

    // --- S37 : échéance pour laquelle le rappel est parti (une nouvelle échéance appelle un nouveau rappel) ---
    // Écrite seulement par la mise à jour conditionnelle AssujettiRepository.noterRappel, jamais par un réimport.
    @Column(name = "rappel_echeance", insertable = false, updatable = false)
    private LocalDate rappelEcheance;

    // --- S11 : traçabilité / horodatage ---
    @Column(name = "imported_at", nullable = false)
    private Instant importedAt;

    @Column(name = "imported_by", nullable = false)
    private String importedBy;

    @Column(name = "import_id", nullable = false)
    private Long importId;

    protected Assujetti() {}  // exigé par JPA

    public Assujetti(String cin) { this.cin = cin; }

    /**
     * Remplit / met à jour la fiche et recalcule les échéances (S13) à chaque modification, avec le délai légal
     * de déclaration initiale en vigueur (S73).
     */
    public void remplir(String nom, String prenom, String email, String fonction, String organisme,
                        LocalDate dateEntreeFonction, Categorie categorie, Ressort ressort, int delaiDeclarationMois,
                        Instant importedAt, String importedBy, Long importId) {
        this.categorie = categorie;
        this.ressort = ressort;
        this.nom = nom;
        this.prenom = prenom;
        this.email = email;
        this.fonction = fonction;
        this.organisme = organisme;
        this.dateEntreeFonction = dateEntreeFonction;
        this.echeanceDeclaration = EcheanceCalculator.echeanceDeclaration(dateEntreeFonction, delaiDeclarationMois);
        this.echeanceRenouvellement = EcheanceCalculator.echeanceRenouvellement(dateEntreeFonction, delaiDeclarationMois);
        this.importedAt = importedAt;
        this.importedBy = importedBy;
        this.importId = importId;
    }

    /** S69 - Changement de catégorie par l'autorité de tutelle, tracé (qui, quand). */
    public void changerCategorie(Categorie nouvelle, Instant le, String par) {
        this.categorie = nouvelle;
        this.categorieModifieeLe = le;
        this.categorieModifieePar = par;
    }

    /** S37 - Aucun rappel n'est encore parti pour l'échéance actuelle (fiche nouvelle ou échéance recalculée). */
    public boolean rappelAEnvoyer() { return echeanceDeclaration != null && !echeanceDeclaration.equals(rappelEcheance); }

    public Long getId() { return id; }
    public Categorie getCategorie() { return categorie; }
    public Ressort getRessort() { return ressort; }
    public Instant getCategorieModifieeLe() { return categorieModifieeLe; }
    public String getCategorieModifieePar() { return categorieModifieePar; }
    public String getCin() { return cin; }
    public String getNom() { return nom; }
    public String getPrenom() { return prenom; }
    public String getEmail() { return email; }
    public String getFonction() { return fonction; }
    public String getOrganisme() { return organisme; }
    public LocalDate getDateEntreeFonction() { return dateEntreeFonction; }
    public LocalDate getEcheanceDeclaration() { return echeanceDeclaration; }
    public LocalDate getEcheanceRenouvellement() { return echeanceRenouvellement; }
    public LocalDate getRappelEcheance() { return rappelEcheance; }
    public Instant getImportedAt() { return importedAt; }
    public String getImportedBy() { return importedBy; }
    public Long getImportId() { return importId; }
}
