package ma.ensa.dop.workflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import ma.ensa.dop.workflow.crypto.TexteChiffreConverter;

import java.time.Instant;

/**
 * S31/S33 - Un écart entre la déclaration et une administration (bien ou revenu qu'elle connaît et que la déclaration
 * ne montre pas), et sa qualification par le magistrat. Référence et détail sont chiffrés au repos (S53) : ce sont
 * des données de patrimoine.
 */
@Entity
@Table(name = "ecarts", indexes = @Index(name = "idx_ecart_rapprochement", columnList = "rapprochement_id"))
public class Ecart {
    public static final int REFERENCE_MAX = 200;
    public static final int DETAIL_MAX = 1000;
    public static final int COLONNE_REFERENCE = 1700;
    public static final int COLONNE_DETAIL = 5400;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "rapprochement_id", nullable = false, updatable = false)
    private Rapprochement rapprochement;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private SourceAdministration source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 40)
    private TypeEcart type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private Correspondance correspondance;

    @Convert(converter = TexteChiffreConverter.class)
    @Column(nullable = false, updatable = false, length = COLONNE_REFERENCE)
    private String reference;                    // ex. titre foncier, immatriculation, année d'imposition

    @Convert(converter = TexteChiffreConverter.class)
    @Column(nullable = false, updatable = false, length = COLONNE_DETAIL)
    private String detail;                       // ce que l'administration connaît, et ce que la déclaration montre

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StatutEcart statut;

    @Column(name = "decide_le")
    private Instant decideLe;

    @Column(name = "decide_par", length = 254)
    private String decidePar;

    @Version
    private Long version;                        // deux magistrats qualifient le même écart : le second reçoit 409

    protected Ecart() { }

    public Ecart(Rapprochement rapprochement, SourceAdministration source, TypeEcart type, Correspondance correspondance,
                 String reference, String detail) {
        this.rapprochement = rapprochement;
        this.source = source;
        this.type = type;
        this.correspondance = correspondance;
        this.reference = reference;
        this.detail = detail;
        this.statut = StatutEcart.A_EXAMINER;
    }

    /** S33 - Faux positif ou confirmé ; la décision précédente reste dans l'historique ({@link DecisionEcart}). */
    public void qualifier(StatutEcart decision, String magistrat, Instant quand) {
        this.statut = decision;
        this.decidePar = magistrat;
        this.decideLe = quand;
    }

    public Long getId() { return id; }
    public Rapprochement getRapprochement() { return rapprochement; }
    public SourceAdministration getSource() { return source; }
    public TypeEcart getType() { return type; }
    public Correspondance getCorrespondance() { return correspondance; }
    public String getReference() { return reference; }
    public String getDetail() { return detail; }
    public StatutEcart getStatut() { return statut; }
    public Instant getDecideLe() { return decideLe; }
    public String getDecidePar() { return decidePar; }
}
