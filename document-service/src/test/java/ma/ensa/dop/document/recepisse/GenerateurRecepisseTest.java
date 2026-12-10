package ma.ensa.dop.document.recepisse;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.apache.pdfbox.text.PDFTextStripper;
import org.bouncycastle.asn1.cms.CMSAttributes;
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** S24 - Contenu du récépissé, signature PAdES vérifiable, et détection de toute modification. */
class GenerateurRecepisseTest {
    private static final Clock HORLOGE = Clock.fixed(Instant.parse("2026-12-10T10:15:30Z"), ZoneOffset.UTC);
    private static final DepotDeclaration DEPOT = new DepotDeclaration(43L, "DOP-2026-000043", "Sara@Test.ma",
        "INITIALE", 2026, Instant.parse("2026-12-10T09:59:58Z"));

    private static CleSignature cle;
    private static byte[] pdf;

    @BeforeAll static void generer() {
        cle = FournisseurCleSignature.autoSignee(HORLOGE);
        pdf = new GenerateurRecepisse(cle).generer(DEPOT, "REC-2026-7K3M9Q2XHD", HORLOGE.instant());
    }

    @Test void the_receipt_shows_the_unique_numbers_and_the_timestamps() throws Exception {
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(doc.getNumberOfPages()).isOne();
            String texte = new PDFTextStripper().getText(doc);
            assertThat(texte)
                .contains("Récépissé de dépôt")
                .contains("REC-2026-7K3M9Q2XHD")                       // numéro unique du récépissé
                .contains("DOP-2026-000043")                           // numéro de dépôt
                .contains("Déclaration initiale")
                .contains("sara@test.ma")
                .contains(heureDuMaroc(DEPOT.soumiseLe()))             // dépôt
                .contains(heureDuMaroc(HORLOGE.instant()))             // établissement du récépissé
                .contains("DÉMONSTRATEUR ACADÉMIQUE")
                .contains(cle.empreinteCertificat().substring(0, 24));
            assertThat(doc.getDocumentInformation().getTitle()).isEqualTo("Récépissé de dépôt DOP-2026-000043");
        }
    }

    @Test void the_whole_file_is_covered_by_a_valid_pades_signature() throws Exception {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(doc.getSignatureDictionaries()).hasSize(1);
            PDSignature signature = doc.getLastSignatureDictionary();
            assertThat(signature.getSubFilter()).isEqualTo("ETSI.CAdES.detached");
            assertThat(signature.getSignDate().toInstant()).isEqualTo(HORLOGE.instant());
            int[] plage = signature.getByteRange();
            assertThat(plage[0]).isZero();
            assertThat(plage[2] + plage[3]).isEqualTo(pdf.length);     // jusqu'au dernier octet du fichier

            CMSSignedData cms = VerificationSignature.cms(signature, pdf);
            SignerInformation signataire = cms.getSignerInfos().getSigners().iterator().next();
            X509CertificateHolder certificat = (X509CertificateHolder) cms.getCertificates()
                .getMatches(signataire.getSID()).iterator().next();
            assertThat(certificat.getEncoded()).isEqualTo(cle.certificat().getEncoded());
            assertThat(signataire.verify(new JcaSimpleSignerInfoVerifierBuilder().build(certificat))).isTrue();
            // PAdES : certificat du signataire lié par l'attribut signé ESS, heure dans le PDF et pas dans le CMS.
            assertThat(signataire.getSignedAttributes().get(PKCSObjectIdentifiers.id_aa_signingCertificateV2)).isNotNull();
            assertThat(signataire.getSignedAttributes().get(CMSAttributes.signingTime)).isNull();
        }
    }

    @Test void any_modification_of_the_file_breaks_the_signature() throws Exception {
        assertThat(VerificationSignature.valide(pdf)).isTrue();

        // Un seul octet changé (ici la version annoncée dans l'en-tête, le fichier reste lisible).
        byte[] unOctet = Arrays.copyOf(pdf, pdf.length);
        unOctet[7] = (byte) (unOctet[7] == '7' ? '6' : '7');
        assertThat(VerificationSignature.valide(unOctet)).isFalse();

        // Récépissé ouvert, retouché puis réenregistré avec un outil PDF.
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            doc.getDocumentInformation().setTitle("Récépissé de dépôt DOP-2026-000044");
            ByteArrayOutputStream retouche = new ByteArrayOutputStream();
            doc.save(retouche);
            assertThat(VerificationSignature.valide(retouche.toByteArray())).isFalse();
        }
    }

    @Test void a_provided_pkcs12_keystore_is_used_instead_of_an_ephemeral_certificate() throws Exception {
        CleSignature fournie = FournisseurCleSignature.autoSignee(HORLOGE);
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(null, null);
        ks.setKeyEntry("recepisses", fournie.clePrivee(), "mdp-de-test".toCharArray(),
            fournie.chaine().toArray(new Certificate[0]));
        ByteArrayOutputStream fichier = new ByteArrayOutputStream();
        ks.store(fichier, "mdp-de-test".toCharArray());
        String base64 = Base64.getEncoder().encodeToString(fichier.toByteArray());

        CleSignature chargee = FournisseurCleSignature.depuisKeystore(base64, "mdp-de-test", HORLOGE);
        assertThat(chargee.ephemere()).isFalse();
        assertThat(chargee.certificat()).isEqualTo(fournie.certificat());
        byte[] signe = new GenerateurRecepisse(chargee).generer(DEPOT, "REC-2026-AAAAAAAAAA", HORLOGE.instant());
        assertThat(VerificationSignature.valide(signe)).isTrue();

        assertThatThrownBy(() -> FournisseurCleSignature.depuisKeystore(base64, "mauvais", HORLOGE))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("RECEPISSE_KEYSTORE_PASSWORD");
        assertThatThrownBy(() -> FournisseurCleSignature.depuisKeystore("pas du base64 !", "x", HORLOGE))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("Base64");
        Clock dansTroisAns = Clock.offset(HORLOGE, java.time.Duration.ofDays(3 * 365));
        assertThatThrownBy(() -> FournisseurCleSignature.depuisKeystore(base64, "mdp-de-test", dansTroisAns))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("n'est pas valide");
    }

    @Test void characters_outside_the_pdf_standard_fonts_are_replaced() {
        byte[] signe = new GenerateurRecepisse(cle).generer(new DepotDeclaration(44L, "DOP-2026-000044",
            "agent@exemple.ma", "CESSATION", 2026, HORLOGE.instant()), "REC-2026-BBBBBBBBBB", HORLOGE.instant());
        assertThat(VerificationSignature.valide(signe)).isTrue();
        assertThat(GenerateurRecepisse.imprimable(new org.apache.pdfbox.pdmodel.font.PDType1Font(
            org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), "été 東京")).isEqualTo("été ??");
    }

    /** Heure légale du Maroc selon la base des fuseaux du JDK (Africa/Casablanca, règles changeantes). */
    static String heureDuMaroc(Instant instant) {
        return DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm:ss").format(instant.atZone(GenerateurRecepisse.FUSEAU));
    }
}
