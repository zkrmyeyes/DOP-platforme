package ma.ensa.dop.workflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * S31 - Résultat du rapprochement d'une déclaration déposée avec les administrations, reçu de reconciliation-service.
 * Rangé par déclaration (et non par dossier) : il peut arriver avant que le dossier de suivi soit ouvert. Un seul par
 * déclaration ; ses écarts sont dans {@link Ecart}.
 */
@Entity
@Table(name = "rapprochements",
    uniqueConstraints = @UniqueConstraint(name = "uk_rapprochement_declaration", columnNames = "declaration_id"))
public class Rapprochement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "declaration_id", nullable = false, updatable = false)
    private Long declarationId;

    @Column(name = "numero_depot", nullable = false, updatable = false, length = 40)
    private String numeroDepot;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private Ressort ressort;

    /** Administrations interrogées, séparées par des virgules (ex. "DGI,ANCFCC,NARSA"). */
    @Column(nullable = false, updatable = false, length = 100)
    private String sources;

    @Column(name = "recu_le", nullable = false, updatable = false)
    private Instant recuLe;

    /** S32 : moment où les magistrats du ressort ont été prévenus des écarts (une seule fois). */
    @Column(name = "annonce_le")
    private Instant annonceLe;

    protected Rapprochement() { }

    public Rapprochement(Long declarationId, String numeroDepot, Ressort ressort, List<SourceAdministration> sources,
                         Instant recuLe) {
        this.declarationId = declarationId;
        this.numeroDepot = numeroDepot;
        this.ressort = ressort;
        this.sources = String.join(",", sources.stream().map(Enum::name).toList());
        this.recuLe = recuLe;
    }

    public void annonce(Instant quand) { this.annonceLe = quand; }

    public Long getId() { return id; }
    public Long getDeclarationId() { return declarationId; }
    public String getNumeroDepot() { return numeroDepot; }
    public Ressort getRessort() { return ressort; }
    public Instant getRecuLe() { return recuLe; }
    public Instant getAnnonceLe() { return annonceLe; }

    public List<SourceAdministration> getSources() {
        return Arrays.stream(sources.split(",")).filter(s -> !s.isBlank()).map(SourceAdministration::valueOf).toList();
    }
}
