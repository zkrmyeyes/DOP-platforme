package ma.ensa.dop.document.entity;

import jakarta.persistence.Basic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * S24 - Récépissé signé d'un dépôt. Un seul par dépôt (contrainte d'unicité) : l'événement RabbitMQ et le
 * premier téléchargement peuvent le demander en même temps, un seul est conservé.
 * S23 - Le PDF est chiffré au repos (AES-256-GCM, contexte lié au numéro de récépissé).
 */
@Entity
@Table(name = "recepisses", uniqueConstraints = {
    @UniqueConstraint(name = "uk_recepisse_numero", columnNames = "numero"),
    @UniqueConstraint(name = "uk_recepisse_depot", columnNames = {"declaration_id", "numero_depot", "declarant_email"})})
public class Recepisse {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 32)
    private String numero;                      // "REC-2026-7K3M9Q2XHD" : unique, imprimé sur le récépissé

    @Column(name = "declaration_id", nullable = false)
    private Long declarationId;

    @Column(name = "numero_depot", nullable = false, length = 32)
    private String numeroDepot;

    @Column(name = "declarant_email", nullable = false, length = 254)
    private String declarantEmail;

    @Column(name = "etabli_le", nullable = false)
    private Instant etabliLe;

    @Column(name = "empreinte_sha256", nullable = false, length = 64)
    private String empreinteSha256;             // du PDF signé, avant chiffrement

    @JdbcTypeCode(SqlTypes.VARBINARY)   // S59 : colonne bytea sous PostgreSQL (pas de large object oid à purger)
    @Basic(fetch = FetchType.LAZY)
    @Column(name = "contenu_chiffre", nullable = false)
    private byte[] contenuChiffre;

    protected Recepisse() { }

    public Recepisse(String numero, Long declarationId, String numeroDepot, String declarantEmail, Instant etabliLe,
                     String empreinteSha256, byte[] contenuChiffre) {
        this.numero = numero;
        this.declarationId = declarationId;
        this.numeroDepot = numeroDepot;
        this.declarantEmail = declarantEmail;
        this.etabliLe = etabliLe;
        this.empreinteSha256 = empreinteSha256;
        this.contenuChiffre = contenuChiffre;
    }

    /** Contexte de chiffrement (AAD) : le PDF ne se déchiffre que sous son propre numéro. */
    public static String contexte(String numero) { return "recepisse:" + numero; }

    public Long getId() { return id; }
    public String getNumero() { return numero; }
    public Long getDeclarationId() { return declarationId; }
    public String getNumeroDepot() { return numeroDepot; }
    public String getDeclarantEmail() { return declarantEmail; }
    public Instant getEtabliLe() { return etabliLe; }
    public String getEmpreinteSha256() { return empreinteSha256; }
    public byte[] getContenuChiffre() { return contenuChiffre; }
}
