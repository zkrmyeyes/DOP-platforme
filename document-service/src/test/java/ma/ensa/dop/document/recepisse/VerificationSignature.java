package ma.ensa.dop.document.recepisse;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.bouncycastle.asn1.ASN1InputStream;
import org.bouncycastle.asn1.cms.ContentInfo;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;

import java.io.IOException;

/** Outil de test : vérifie la signature d'un récépissé comme le ferait un lecteur PDF. */
public final class VerificationSignature {
    private VerificationSignature() { }

    /** Signature CMS du PDF, appliquée aux octets désignés par /ByteRange. */
    public static CMSSignedData cms(PDSignature signature, byte[] fichier) throws IOException, CMSException {
        // /Contents est complété par des zéros jusqu'à la taille réservée : on ne lit que l'objet ASN.1.
        try (ASN1InputStream in = new ASN1InputStream(signature.getContents(fichier))) {
            return new CMSSignedData(new CMSProcessableByteArray(signature.getSignedContent(fichier)),
                ContentInfo.getInstance(in.readObject()));
        }
    }

    /** Vérification complète : empreinte du contenu signé + signature RSA du certificat embarqué. */
    public static boolean valide(byte[] fichier) {
        try (PDDocument doc = Loader.loadPDF(fichier)) {
            CMSSignedData cms = cms(doc.getLastSignatureDictionary(), fichier);
            SignerInformation signataire = cms.getSignerInfos().getSigners().iterator().next();
            X509CertificateHolder certificat = (X509CertificateHolder) cms.getCertificates()
                .getMatches(signataire.getSID()).iterator().next();
            return signataire.verify(new JcaSimpleSignerInfoVerifierBuilder().build(certificat));
        } catch (Exception e) {
            return false;
        }
    }
}
