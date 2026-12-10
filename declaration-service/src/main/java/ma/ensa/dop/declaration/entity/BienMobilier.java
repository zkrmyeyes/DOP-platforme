package ma.ensa.dop.declaration.entity;

import jakarta.persistence.*;
import ma.ensa.dop.declaration.crypto.MontantChiffreConverter;
import ma.ensa.dop.declaration.crypto.TexteChiffreConverter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.math.BigDecimal;
import java.time.Instant;

/** S16 - Un bien mobilier (véhicule, titres, compte...). Une déclaration peut en contenir plusieurs. */
@Entity
@Table(name = "biens_mobiliers")
public class BienMobilier {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Le bien appartient à UNE déclaration. Si la déclaration est supprimée, ses biens le sont aussi. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "declaration_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Declaration declaration;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CategorieBienMobilier categorie;

    @Convert(converter = TexteChiffreConverter.class)   // S53 : chiffré AES-256-GCM au repos
    @Column(nullable = false, length = 1700)            // 300 caractères saisis max, chiffré + Base64 plus long
    private String designation;

    @Convert(converter = MontantChiffreConverter.class) // S53 : chiffré AES-256-GCM au repos
    @Column(name = "valeur_estimee", nullable = false, length = 100)
    private BigDecimal valeurEstimee;                   // en dirhams (MAD)

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BienMobilier() {}                         // exigé par JPA

    public BienMobilier(Declaration declaration, CategorieBienMobilier categorie, String designation,
                        BigDecimal valeurEstimee, Instant maintenant) {
        this.declaration = declaration;
        this.createdAt = maintenant;
        modifier(categorie, designation, valeurEstimee, maintenant);
    }

    public void modifier(CategorieBienMobilier categorie, String designation, BigDecimal valeurEstimee, Instant maintenant) {
        this.categorie = categorie;
        this.designation = designation;
        this.valeurEstimee = valeurEstimee;
        this.updatedAt = maintenant;
    }

    public Long getId() { return id; }
    public CategorieBienMobilier getCategorie() { return categorie; }
    public String getDesignation() { return designation; }
    public BigDecimal getValeurEstimee() { return valeurEstimee; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
