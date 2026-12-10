package ma.ensa.dop.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * S68 - Lien « mot de passe oublié » : seule l'empreinte SHA-256 du jeton est gardée (une fuite de la base ne donne
 * aucun lien utilisable). Usage unique, durée de vie limitée ; une nouvelle demande annule les précédentes.
 */
@Entity
@Table(name = "jetons_reinitialisation", indexes = @Index(name = "idx_jeton_utilisateur", columnList = "utilisateurId"))
public class JetonReinitialisation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long utilisateurId;

    @Column(nullable = false, unique = true, length = 64)
    private String empreinte;

    @Column(nullable = false)
    private Instant creeLe;

    @Column(nullable = false)
    private Instant expireLe;

    private Instant utiliseLe;

    protected JetonReinitialisation() { }

    public JetonReinitialisation(Long utilisateurId, String empreinte, Instant creeLe, Instant expireLe) {
        this.utilisateurId = utilisateurId;
        this.empreinte = empreinte;
        this.creeLe = creeLe;
        this.expireLe = expireLe;
    }

    public boolean utilisable(Instant maintenant) { return utiliseLe == null && maintenant.isBefore(expireLe); }

    public void consommer(Instant maintenant) { this.utiliseLe = maintenant; }

    public Long getUtilisateurId() { return utilisateurId; }
    public Instant getCreeLe() { return creeLe; }
    public Instant getExpireLe() { return expireLe; }
}
