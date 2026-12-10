package ma.ensa.dop.document.recepisse;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.SignatureOptions;
import org.bouncycastle.asn1.ASN1Encoding;
import org.bouncycastle.asn1.DERSet;
import org.bouncycastle.asn1.cms.Attribute;
import org.bouncycastle.asn1.cms.AttributeTable;
import org.bouncycastle.asn1.cms.CMSAttributes;
import org.bouncycastle.asn1.ess.ESSCertIDv2;
import org.bouncycastle.asn1.ess.SigningCertificateV2;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.IssuerSerial;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.DefaultSignedAttributeTableGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.GregorianCalendar;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * S24 - Récépissé PDF de dépôt : numéro unique, horodatage (dépôt et établissement) et signature électronique
 * PAdES (CMS détaché, SHA-256 avec RSA, attribut signing-certificate-v2) couvrant tout le fichier.
 * Aucun contenu métier de la déclaration n'y figure : seulement les références du dépôt.
 */
@Component
public class GenerateurRecepisse {
    public static final ZoneId FUSEAU = ZoneId.of("Africa/Casablanca");
    private static final DateTimeFormatter DATE_HEURE = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm:ss", Locale.FRANCE);

    private static final float MARGE = 56f;
    private static final float[] ARDOISE = {0.16f, 0.22f, 0.30f};
    private static final float[] GRIS = {0.38f, 0.42f, 0.48f};
    private static final float[] FOND_CLAIR = {0.95f, 0.96f, 0.97f};

    private final CleSignature cle;

    public GenerateurRecepisse(CleSignature cle) { this.cle = cle; }

    public CleSignature cle() { return cle; }

    /** Récépissé complet : mise en page puis signature. */
    public byte[] generer(DepotDeclaration depot, String numeroRecepisse, Instant etabliLe) {
        try {
            return signer(mettreEnPage(depot, numeroRecepisse, etabliLe), depot, etabliLe);
        } catch (IOException e) {
            throw new UncheckedIOException("Génération du récépissé impossible", e);
        }
    }

    // ------------------------------------------------------------------ mise en page

    private byte[] mettreEnPage(DepotDeclaration depot, String numero, Instant etabliLe) throws IOException {
        PDFont normal = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        PDFont gras = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
        PDFont mono = new PDType1Font(Standard14Fonts.FontName.COURIER);
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            float largeur = page.getMediaBox().getWidth();
            float hauteur = page.getMediaBox().getHeight();
            float utile = largeur - 2 * MARGE;

            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                // Bandeau : démonstrateur, données de test (S49)
                rectangle(cs, 0, hauteur - 30, largeur, 30, ARDOISE);
                texteCentre(cs, gras, 9, largeur, hauteur - 19, new float[]{1, 1, 1},
                    "DÉMONSTRATEUR ACADÉMIQUE — DONNÉES DE TEST, DOCUMENT SANS VALEUR LÉGALE");

                float y = hauteur - 92;
                texte(cs, gras, 22, MARGE, y, ARDOISE, "Récépissé de dépôt");
                y -= 20;
                texte(cs, normal, 11, MARGE, y, GRIS, "Déclaration obligatoire du patrimoine — plateforme DOP");
                y -= 16;
                rectangle(cs, MARGE, y, utile, 1.2f, ARDOISE);

                y -= 34;
                List<String[]> lignes = List.of(
                    new String[]{"N° de récépissé", numero},
                    new String[]{"N° de dépôt", depot.numeroDepot()},
                    new String[]{"Nature", depot.libelleType()},
                    new String[]{"Année de référence", String.valueOf(depot.anneeReference())},
                    new String[]{"Déclarant", depot.declarantEmail()},
                    new String[]{"Déposée le", DATE_HEURE.format(depot.soumiseLe().atZone(FUSEAU)) + " (heure du Maroc)"},
                    new String[]{"Récépissé établi le", DATE_HEURE.format(etabliLe.atZone(FUSEAU)) + " (heure du Maroc)"});
                for (String[] l : lignes) {
                    texte(cs, gras, 10.5f, MARGE, y, GRIS, l[0]);
                    texte(cs, normal, 12, MARGE + 150, y, ARDOISE, l[1]);
                    y -= 24;
                }

                y -= 12;
                for (String l : couper(normal, 10.5f, utile,
                    "Le présent récépissé atteste que la déclaration identifiée ci-dessus a été déposée sur la plateforme "
                        + "à la date indiquée. Il ne préjuge ni de l'exactitude ni de la complétude de son contenu, qui "
                        + "relèvent de l'examen par la juridiction compétente.")) {
                    texte(cs, normal, 10.5f, MARGE, y, ARDOISE, l);
                    y -= 15;
                }

                // Encadré de signature
                y -= 18;
                float hauteurCadre = 96;
                rectangle(cs, MARGE, y - hauteurCadre + 12, utile, hauteurCadre, FOND_CLAIR);
                float x = MARGE + 12;
                texte(cs, gras, 10.5f, x, y - 4, ARDOISE, "Signature électronique");
                texte(cs, normal, 9, x, y - 20, ARDOISE,
                    "Document signé électroniquement (PAdES, SHA-256 avec RSA) : toute modification l'invalide.");
                texte(cs, normal, 9, x, y - 34, ARDOISE, "Signataire : " + cle.signataire());
                texte(cs, normal, 9, x, y - 48, ARDOISE, "Empreinte SHA-256 du certificat :");
                String empreinte = cle.empreinteCertificat();
                int milieu = empreinte.length() / 2 + 1;               // 16 octets par ligne
                texte(cs, mono, 8.5f, x, y - 61, ARDOISE, empreinte.substring(0, milieu));
                texte(cs, mono, 8.5f, x, y - 73, ARDOISE, empreinte.substring(milieu));

                texteCentre(cs, normal, 8, largeur, 36, GRIS,
                    "Démonstrateur académique — document généré automatiquement par la plateforme DOP — page 1/1");
            }

            PDDocumentInformation info = doc.getDocumentInformation();
            info.setTitle("Récépissé de dépôt " + depot.numeroDepot());
            info.setSubject("Récépissé " + numero);
            info.setAuthor("Plateforme DOP (démonstrateur académique)");
            info.setCreator("document-service");
            info.setCreationDate(GregorianCalendar.from(etabliLe.atZone(FUSEAU)));

            ByteArrayOutputStream sortie = new ByteArrayOutputStream();
            doc.save(sortie);
            return sortie.toByteArray();
        }
    }

    private static void rectangle(PDPageContentStream cs, float x, float y, float l, float h, float[] couleur) throws IOException {
        cs.setNonStrokingColor(couleur[0], couleur[1], couleur[2]);
        cs.addRect(x, y, l, h);
        cs.fill();
    }

    private static void texte(PDPageContentStream cs, PDFont police, float taille, float x, float y, float[] couleur,
                              String contenu) throws IOException {
        cs.beginText();
        cs.setNonStrokingColor(couleur[0], couleur[1], couleur[2]);
        cs.setFont(police, taille);
        cs.newLineAtOffset(x, y);
        cs.showText(imprimable(police, contenu));
        cs.endText();
    }

    private static void texteCentre(PDPageContentStream cs, PDFont police, float taille, float largeurPage, float y,
                                    float[] couleur, String contenu) throws IOException {
        String t = imprimable(police, contenu);
        texte(cs, police, taille, (largeurPage - police.getStringWidth(t) / 1000 * taille) / 2, y, couleur, t);
    }

    /** Les polices standard PDF ne couvrent que WinAnsi : tout autre caractère est remplacé par "?". */
    static String imprimable(PDFont police, String contenu) {
        StringBuilder sb = new StringBuilder(contenu.length());
        contenu.codePoints().forEach(c -> {
            String s = new String(Character.toChars(c));
            try {
                police.encode(s);
                sb.append(s);
            } catch (IllegalArgumentException | IOException e) {
                sb.append('?');
            }
        });
        return sb.toString();
    }

    private static List<String> couper(PDFont police, float taille, float largeurMax, String contenu) throws IOException {
        List<String> lignes = new ArrayList<>();
        StringBuilder ligne = new StringBuilder();
        for (String mot : contenu.split(" ")) {
            String essai = ligne.isEmpty() ? mot : ligne + " " + mot;
            if (police.getStringWidth(essai) / 1000 * taille > largeurMax && !ligne.isEmpty()) {
                lignes.add(ligne.toString());
                ligne = new StringBuilder(mot);
            } else {
                ligne = new StringBuilder(essai);
            }
        }
        if (!ligne.isEmpty()) lignes.add(ligne.toString());
        return lignes;
    }

    // ------------------------------------------------------------------ signature PAdES

    private byte[] signer(byte[] pdf, DepotDeclaration depot, Instant etabliLe) throws IOException {
        try (PDDocument doc = Loader.loadPDF(pdf); SignatureOptions options = new SignatureOptions()) {
            PDSignature signature = new PDSignature();
            signature.setFilter(PDSignature.FILTER_ADOBE_PPKLITE);
            signature.setSubFilter(PDSignature.SUBFILTER_ETSI_CADES_DETACHED);
            signature.setName(cle.signataire());
            signature.setLocation("Plateforme DOP (démonstrateur académique)");
            signature.setReason("Récépissé de dépôt " + depot.numeroDepot());
            signature.setSignDate(GregorianCalendar.from(etabliLe.atZone(FUSEAU)));   // horodatage (/M)
            options.setPreferredSignatureSize(SignatureOptions.DEFAULT_SIGNATURE_SIZE * 2);
            doc.addSignature(signature, this::signatureCms, options);
            ByteArrayOutputStream sortie = new ByteArrayOutputStream();
            doc.saveIncremental(sortie);
            return sortie.toByteArray();
        }
    }

    /** CMS détaché sur les octets du PDF désignés par /ByteRange (tout sauf la signature elle-même). */
    private byte[] signatureCms(InputStream contenu) throws IOException {
        try {
            X509Certificate certificat = cle.certificat();
            JcaSignerInfoGeneratorBuilder signataire = new JcaSignerInfoGeneratorBuilder(
                new JcaDigestCalculatorProviderBuilder().build());
            signataire.setSignedAttributeGenerator(new AttributsPades(certificatSignataire(certificat)));
            CMSSignedDataGenerator generateur = new CMSSignedDataGenerator();
            generateur.addSignerInfoGenerator(signataire.build(
                new JcaContentSignerBuilder("SHA256withRSA").build(cle.clePrivee()), certificat));
            generateur.addCertificates(new JcaCertStore(cle.chaine()));
            return generateur.generate(new CMSProcessableByteArray(contenu.readAllBytes()), false)
                .getEncoded(ASN1Encoding.DER);
        } catch (GeneralSecurityException | OperatorCreationException | CMSException e) {
            throw new IOException("Signature du récépissé impossible", e);
        }
    }

    /** Attribut ESS signing-certificate-v2 (exigé par PAdES) : lie la signature au certificat du signataire. */
    private static Attribute certificatSignataire(X509Certificate certificat) throws GeneralSecurityException {
        byte[] empreinte = MessageDigest.getInstance("SHA-256").digest(certificat.getEncoded());
        IssuerSerial emetteur = new IssuerSerial(
            new GeneralNames(new GeneralName(X500Name.getInstance(certificat.getIssuerX500Principal().getEncoded()))),
            certificat.getSerialNumber());
        return new Attribute(PKCSObjectIdentifiers.id_aa_signingCertificateV2,
            new DERSet(new SigningCertificateV2(new ESSCertIDv2[]{new ESSCertIDv2(empreinte, emetteur)})));
    }

    /** Attributs signés PAdES : pas de signing-time dans le CMS (l'heure de signature est dans le PDF, /M). */
    private static final class AttributsPades extends DefaultSignedAttributeTableGenerator {
        AttributsPades(Attribute certificatSignataire) { super(new AttributeTable(certificatSignataire)); }

        @Override
        @SuppressWarnings({"rawtypes", "unchecked"})
        protected Hashtable createStandardAttributeTable(Map parameters) {
            Hashtable table = super.createStandardAttributeTable(parameters);
            table.remove(CMSAttributes.signingTime);
            return table;
        }
    }
}
