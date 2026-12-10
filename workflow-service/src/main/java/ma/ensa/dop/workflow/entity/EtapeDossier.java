package ma.ensa.dop.workflow.entity;

import jakarta.persistence.Column;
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

import java.time.Instant;

/**
 * Historique d'un dossier : chaque changement de statut (qui, quand, de quel statut vers lequel).
 * Jamais modifié ni supprimé. Le libellé ne reprend aucun contenu métier (ni motif, ni observation).
 */
@Entity
@Table(name = "etapes_dossier", indexes = @Index(name = "idx_etape_dossier", columnList = "dossier_id"))
public class EtapeDossier {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "dossier_id", nullable = false, updatable = false)
    private Dossier dossier;

    @Enumerated(EnumType.STRING)
    @Column(name = "ancien_statut", updatable = false, length = 30)
    private StatutDossier ancienStatut;          // null pour l'ouverture du dossier

    @Enumerated(EnumType.STRING)
    @Column(name = "nouveau_statut", nullable = false, updatable = false, length = 30)
    private StatutDossier nouveauStatut;

    @Column(nullable = false, updatable = false, length = 254)
    private String acteur;                       // e-mail du magistrat, ou "systeme"

    @Column(name = "survenue_le", nullable = false, updatable = false)
    private Instant survenueLe;

    @Column(nullable = false, updatable = false, length = 200)
    private String libelle;

    protected EtapeDossier() { }

    public EtapeDossier(Dossier dossier, StatutDossier ancienStatut, StatutDossier nouveauStatut,
                        String acteur, Instant survenueLe, String libelle) {
        this.dossier = dossier;
        this.ancienStatut = ancienStatut;
        this.nouveauStatut = nouveauStatut;
        this.acteur = acteur;
        this.survenueLe = survenueLe;
        this.libelle = libelle;
    }

    public Long getId() { return id; }
    public StatutDossier getAncienStatut() { return ancienStatut; }
    public StatutDossier getNouveauStatut() { return nouveauStatut; }
    public String getActeur() { return acteur; }
    public Instant getSurvenueLe() { return survenueLe; }
    public String getLibelle() { return libelle; }
}
