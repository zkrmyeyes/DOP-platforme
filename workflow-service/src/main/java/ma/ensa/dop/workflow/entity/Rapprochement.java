package ma.ensa.dop.workflow.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import ma.ensa.dop.workflow.crypto.TexteChiffreConverter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * S31 - Résultat du rapprochement d'une déclaration déposée avec les administrations, reçu de reconciliation-service.
 * Rangé par déclaration (et non par dossier) : il peut arriver avant que le dossier de suivi soit ouvert. Un seul par
 * déclaration ; ses écarts sont dans {@link Ecart}.
 * S34 à S36 - Avec lui, le score de risque de la déclaration (0 à 100, niveau), en clair pour trier les dossiers, et
 * ses facteurs principaux, chiffrés au repos ; absents pour un rapprochement reçu avant S34.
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

    @Column(name = "score_risque", updatable = false)
    private Integer scoreRisque;                 // S34 : 0 à 100

    @Enumerated(EnumType.STRING)
    @Column(name = "niveau_risque", updatable = false, length = 10)
    private NiveauRisque niveauRisque;

    /** S36 : "CODE:valeur:part" séparés par des ";" (au plus 7), chiffrés au repos. */
    @Convert(converter = TexteChiffreConverter.class)
    @Column(name = "facteurs_risque", updatable = false, length = 1000)
    private String facteursRisque;

    @Column(name = "modele_risque", updatable = false, length = 40)
    private String modeleRisque;                 // version du modèle qui a calculé le score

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

    /** S34 à S36 - Score de risque reçu avec le rapprochement (à l'enregistrement seulement). */
    public void noterRisque(int score, NiveauRisque niveau, List<FacteurDuScore> facteurs, String modele) {
        this.scoreRisque = score;
        this.niveauRisque = niveau;
        this.facteursRisque = facteurs.stream()
            .map(f -> f.code().name() + ":" + f.valeur().setScale(2, RoundingMode.HALF_UP).toPlainString() + ":" + f.part())
            .collect(Collectors.joining(";"));
        this.modeleRisque = modele;
    }

    public Long getId() { return id; }
    public Long getDeclarationId() { return declarationId; }
    public String getNumeroDepot() { return numeroDepot; }
    public Ressort getRessort() { return ressort; }
    public Instant getRecuLe() { return recuLe; }
    public Instant getAnnonceLe() { return annonceLe; }
    public Integer getScoreRisque() { return scoreRisque; }
    public NiveauRisque getNiveauRisque() { return niveauRisque; }
    public String getModeleRisque() { return modeleRisque; }

    /** S36 - Facteurs principaux du score, du plus fort au plus faible ; vide sans score. */
    public List<FacteurDuScore> getFacteursRisque() {
        if (facteursRisque == null || facteursRisque.isBlank()) return List.of();
        return Arrays.stream(facteursRisque.split(";")).map(f -> f.split(":"))
            .map(c -> new FacteurDuScore(FacteurRisque.valueOf(c[0]), new BigDecimal(c[1]), Integer.parseInt(c[2])))
            .toList();
    }

    public List<SourceAdministration> getSources() {
        return Arrays.stream(sources.split(",")).filter(s -> !s.isBlank()).map(SourceAdministration::valueOf).toList();
    }
}
