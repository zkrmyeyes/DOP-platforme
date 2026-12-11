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
import ma.ensa.dop.workflow.crypto.TexteChiffreConverter;

import java.time.Instant;

/**
 * S33 - Historique des décisions sur un écart (qui, quand, quoi, pourquoi) : jamais modifié ni supprimé. Le motif est
 * chiffré au repos comme les autres textes du magistrat.
 */
@Entity
@Table(name = "decisions_ecart", indexes = @Index(name = "idx_decision_ecart", columnList = "ecart_id"))
public class DecisionEcart {
    public static final int MOTIF_MAX = 1000;
    public static final int COLONNE_MOTIF = 5400;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ecart_id", nullable = false, updatable = false)
    private Ecart ecart;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private StatutEcart decision;

    @Convert(converter = TexteChiffreConverter.class)
    @Column(nullable = false, updatable = false, length = COLONNE_MOTIF)
    private String motif;

    @Column(nullable = false, updatable = false, length = 254)
    private String magistrat;

    @Column(name = "decide_le", nullable = false, updatable = false)
    private Instant decideLe;

    protected DecisionEcart() { }

    public DecisionEcart(Ecart ecart, StatutEcart decision, String motif, String magistrat, Instant decideLe) {
        this.ecart = ecart;
        this.decision = decision;
        this.motif = motif;
        this.magistrat = magistrat;
        this.decideLe = decideLe;
    }

    public Long getId() { return id; }
    public Ecart getEcart() { return ecart; }
    public StatutEcart getDecision() { return decision; }
    public String getMotif() { return motif; }
    public String getMagistrat() { return magistrat; }
    public Instant getDecideLe() { return decideLe; }
}
