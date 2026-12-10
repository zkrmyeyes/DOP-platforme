package ma.ensa.dop.document.entity;

import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * S22 - Pièce justificative jointe à une déclaration (PDF ou image).
 * S23 - Contenu ET nom d'origine chiffrés en AES-256-GCM ; seuls le type, la taille et l'empreinte sont en clair.
 */
@Entity
@Table(name = "pieces_justificatives")
public class PieceJustificative {
    @Id
    @Column(length = 36)
    private String id;                          // UUID : non devinable dans une URL

    @Column(name = "declaration_id", nullable = false)
    private Long declarationId;

    @Column(name = "declarant_email", nullable = false, length = 254)
    private String declarantEmail;              // propriétaire (sub du JWT au dépôt)

    @Column(name = "nom_chiffre", nullable = false, length = 1000)
    private String nomChiffre;                  // nom d'origine, chiffré (il peut être parlant : "acte_villa_rabat.pdf")

    @Column(name = "type_mime", nullable = false, length = 50)
    private String typeMime;                    // déterminé par le contenu (signature), pas par le navigateur

    @Column(nullable = false)
    private long taille;                        // octets, avant chiffrement

    @Column(name = "empreinte_sha256", nullable = false, length = 64)
    private String empreinteSha256;             // intégrité, reprise sur le récépissé (S24)

    @JdbcTypeCode(SqlTypes.VARBINARY)   // S59 : colonne bytea sous PostgreSQL (pas de large object oid à purger)
    @Basic(fetch = FetchType.LAZY)
    @Column(name = "contenu_chiffre", nullable = false)
    private byte[] contenuChiffre;

    @Column(name = "deposee_le", nullable = false)
    private Instant deposeeLe;

    protected PieceJustificative() { }          // exigé par JPA

    public PieceJustificative(String id, Long declarationId, String declarantEmail, String nomChiffre, String typeMime,
                              long taille, String empreinteSha256, byte[] contenuChiffre, Instant deposeeLe) {
        this.id = id;
        this.declarationId = declarationId;
        this.declarantEmail = declarantEmail;
        this.nomChiffre = nomChiffre;
        this.typeMime = typeMime;
        this.taille = taille;
        this.empreinteSha256 = empreinteSha256;
        this.contenuChiffre = contenuChiffre;
        this.deposeeLe = deposeeLe;
    }

    /** Contexte lié au chiffré (AAD) : le contenu ne se déchiffre que pour CETTE pièce. */
    public static String contexte(String id) { return "piece:" + id; }

    public String getId() { return id; }
    public Long getDeclarationId() { return declarationId; }
    public String getDeclarantEmail() { return declarantEmail; }
    public String getNomChiffre() { return nomChiffre; }
    public String getTypeMime() { return typeMime; }
    public long getTaille() { return taille; }
    public String getEmpreinteSha256() { return empreinteSha256; }
    public byte[] getContenuChiffre() { return contenuChiffre; }
    public Instant getDeposeeLe() { return deposeeLe; }
}
