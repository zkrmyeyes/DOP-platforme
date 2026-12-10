package ma.ensa.dop.document.recepisse;

import org.bouncycastle.asn1.x500.RDN;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x500.style.IETFUtils;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.cert.CertificateEncodingException;
import java.security.cert.X509Certificate;
import java.util.HexFormat;
import java.util.List;

/**
 * S24 - Clé privée et chaîne de certificats qui signent les récépissés.
 * "ephemere" : certificat auto-signé généré au démarrage faute de keystore fourni (démonstrateur).
 */
public final class CleSignature {
    private final PrivateKey clePrivee;
    private final List<X509Certificate> chaine;
    private final boolean ephemere;

    public CleSignature(PrivateKey clePrivee, List<X509Certificate> chaine, boolean ephemere) {
        if (chaine.isEmpty()) throw new IllegalArgumentException("Chaîne de certificats vide");
        this.clePrivee = clePrivee;
        this.chaine = List.copyOf(chaine);
        this.ephemere = ephemere;
    }

    PrivateKey clePrivee() { return clePrivee; }

    public List<X509Certificate> chaine() { return chaine; }

    public X509Certificate certificat() { return chaine.get(0); }

    public boolean ephemere() { return ephemere; }

    /** Nom commun (CN) du signataire, ou le sujet complet s'il n'a pas de CN. */
    public String signataire() {
        X500Name sujet = X500Name.getInstance(certificat().getSubjectX500Principal().getEncoded());
        RDN[] cn = sujet.getRDNs(BCStyle.CN);
        return cn.length == 0 ? sujet.toString() : IETFUtils.valueToString(cn[0].getFirst().getValue());
    }

    /** Empreinte SHA-256 du certificat, au format "AB:CD:...", imprimée sur chaque récépissé. */
    public String empreinteCertificat() {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(certificat().getEncoded());
            return HexFormat.ofDelimiter(":").withUpperCase().formatHex(h);
        } catch (NoSuchAlgorithmException | CertificateEncodingException e) {
            throw new IllegalStateException("Empreinte du certificat de signature impossible", e);
        }
    }
}
