package ma.ensa.dop.declaration.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.math.BigDecimal;
import java.time.Instant;

/** S17 - Un revenu perçu pendant l'année précédente. Une déclaration peut en contenir plusieurs. */
@Entity
@Table(name = "revenus")
public class Revenu {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Le revenu appartient à UNE déclaration. Si la déclaration est supprimée, ses revenus le sont aussi. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "declaration_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Declaration declaration;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CategorieRevenu categorie;

    @Column(nullable = false, length = 300)
    private String source;                       // organisme payeur, locataire, société...

    @Column(name = "montant_annuel", nullable = false, precision = 17, scale = 2)
    private BigDecimal montantAnnuel;            // en dirhams (MAD), montant brut de l'année

    @Column(nullable = false)
    private Integer annee;                       // année de perception = année précédant la saisie

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Revenu() {}                        // exigé par JPA

    public Revenu(Declaration declaration, int annee, CategorieRevenu categorie, String source,
                  BigDecimal montantAnnuel, Instant maintenant) {
        this.declaration = declaration;
        this.annee = annee;
        this.createdAt = maintenant;
        modifier(categorie, source, montantAnnuel, maintenant);
    }

    public void modifier(CategorieRevenu categorie, String source, BigDecimal montantAnnuel, Instant maintenant) {
        this.categorie = categorie;
        this.source = source;
        this.montantAnnuel = montantAnnuel;
        this.updatedAt = maintenant;
    }

    public Long getId() { return id; }
    public CategorieRevenu getCategorie() { return categorie; }
    public String getSource() { return source; }
    public BigDecimal getMontantAnnuel() { return montantAnnuel; }
    public Integer getAnnee() { return annee; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
