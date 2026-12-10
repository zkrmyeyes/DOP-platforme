package ma.ensa.dop.declaration.entity;

import jakarta.persistence.*;
import ma.ensa.dop.declaration.crypto.DateChiffreConverter;
import ma.ensa.dop.declaration.crypto.TexteChiffreConverter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.time.LocalDate;

/** S18 - Conjoint ou enfant mineur déclaré avec l'agent. Une déclaration peut en contenir plusieurs. */
@Entity
@Table(name = "beneficiaires")
public class Beneficiaire {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "declaration_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Declaration declaration;

    @Enumerated(EnumType.STRING)
    @Column(name = "lien_parente", nullable = false, length = 20)
    private LienParente lienParente;

    @Convert(converter = TexteChiffreConverter.class)   // S53 : chiffré AES-256-GCM au repos
    @Column(nullable = false, length = 600)
    private String nom;

    @Convert(converter = TexteChiffreConverter.class)
    @Column(nullable = false, length = 600)
    private String prenom;

    @Convert(converter = DateChiffreConverter.class)
    @Column(name = "date_naissance", nullable = false, length = 100)
    private LocalDate dateNaissance;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Beneficiaire() {}                  // exigé par JPA

    public Beneficiaire(Declaration declaration, LienParente lienParente, String nom, String prenom,
                        LocalDate dateNaissance, Instant maintenant) {
        this.declaration = declaration;
        this.createdAt = maintenant;
        modifier(lienParente, nom, prenom, dateNaissance, maintenant);
    }

    public void modifier(LienParente lienParente, String nom, String prenom, LocalDate dateNaissance, Instant maintenant) {
        this.lienParente = lienParente;
        this.nom = nom;
        this.prenom = prenom;
        this.dateNaissance = dateNaissance;
        this.updatedAt = maintenant;
    }

    public Long getId() { return id; }
    public LienParente getLienParente() { return lienParente; }
    public String getNom() { return nom; }
    public String getPrenom() { return prenom; }
    public LocalDate getDateNaissance() { return dateNaissance; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
