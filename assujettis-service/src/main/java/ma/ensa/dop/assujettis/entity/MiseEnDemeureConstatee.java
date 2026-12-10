package ma.ensa.dop.assujettis.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * S74 - Mise en demeure annoncée par workflow-service ("dossier.mise-en-demeure") : seules les références sont
 * gardées (aucun texte d'observation), pour compter les mises en demeure par catégorie au tableau de bord.
 */
@Entity
@Table(name = "mises_en_demeure_constatees", indexes = @Index(name = "idx_med_email", columnList = "declarant_email"))
public class MiseEnDemeureConstatee {
    @Id
    @Column(name = "observation_id")
    private Long observationId;            // une annonce reçue deux fois ne crée pas de doublon

    @Column(name = "declarant_email", nullable = false, length = 254)
    private String declarantEmail;

    @Column(name = "numero_depot", nullable = false, length = 40)
    private String numeroDepot;

    @Column(name = "mise_en_demeure_le", nullable = false)
    private Instant miseEnDemeureLe;

    protected MiseEnDemeureConstatee() {}

    public MiseEnDemeureConstatee(Long observationId, String declarantEmail, String numeroDepot, Instant miseEnDemeureLe) {
        this.observationId = observationId;
        this.declarantEmail = declarantEmail;
        this.numeroDepot = numeroDepot;
        this.miseEnDemeureLe = miseEnDemeureLe;
    }

    public Long getObservationId() { return observationId; }
    public String getDeclarantEmail() { return declarantEmail; }
    public String getNumeroDepot() { return numeroDepot; }
    public Instant getMiseEnDemeureLe() { return miseEnDemeureLe; }
}
