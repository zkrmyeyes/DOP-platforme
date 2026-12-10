package ma.ensa.dop.assujettis.entity;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * S47 - Dépôt d'une déclaration annoncé par declaration-service ("declaration.soumise") : seules les références
 * du dépôt sont gardées (aucun contenu de la déclaration). Sert à l'indicateur de conformité des assujettis.
 */
@Entity
@Table(name = "depots_constates", indexes = @Index(name = "idx_depots_email", columnList = "declarant_email"))
public class DepotConstate {
    @Id
    @Column(name = "declaration_id")
    private Long declarationId;            // une annonce reçue deux fois ne crée pas de doublon

    @Column(name = "declarant_email", nullable = false, length = 254)
    private String declarantEmail;

    @Column(name = "numero_depot", nullable = false, length = 40)
    private String numeroDepot;

    @Column(nullable = false, length = 40)
    private String type;

    @Column(name = "soumise_le", nullable = false)
    private Instant soumiseLe;

    protected DepotConstate() {}

    public DepotConstate(Long declarationId, String declarantEmail, String numeroDepot, String type, Instant soumiseLe) {
        this.declarationId = declarationId; this.declarantEmail = declarantEmail; this.numeroDepot = numeroDepot;
        this.type = type; this.soumiseLe = soumiseLe;
    }

    public Long getDeclarationId() { return declarationId; }
    public String getDeclarantEmail() { return declarantEmail; }
    public String getNumeroDepot() { return numeroDepot; }
    public String getType() { return type; }
    public Instant getSoumiseLe() { return soumiseLe; }
}
