package ma.ensa.dop.apigateway.config;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManagerFactory;
import java.io.IOException;
import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * S57 (NF-01) - Profil tls : la gateway ne répond qu'en HTTPS, et seulement en TLS 1.3. Les certificats sont créés
 * ici comme le fait tls-init en Docker (autorité de test EC P-256, puis certificat du serveur pour localhost), dans un
 * dossier temporaire : aucun certificat n'est versionné.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("tls")
class TlsTests {
    private static Path dossier;
    private static X509Certificate autorite;

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void certificats(DynamicPropertyRegistry registre) throws GeneralSecurityException, IOException {
        dossier = Files.createTempDirectory("dop-tls");
        Instant debut = Instant.now().minus(Duration.ofMinutes(5));
        Date fin = Date.from(debut.plus(Duration.ofDays(1)));

        KeyPair cleAutorite = paireEc();
        X500Name nomAutorite = new X500Name("O=DOP,CN=DOP - autorite de test des tests");
        X509v3CertificateBuilder modeleAutorite = new JcaX509v3CertificateBuilder(nomAutorite, serie(),
            Date.from(debut), fin, nomAutorite, cleAutorite.getPublic());
        modeleAutorite.addExtension(Extension.basicConstraints, true, new BasicConstraints(0));
        modeleAutorite.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
        autorite = signer(modeleAutorite, cleAutorite);

        KeyPair cleServeur = paireEc();
        X509v3CertificateBuilder modeleServeur = new JcaX509v3CertificateBuilder(nomAutorite, serie(),
            Date.from(debut), fin, new X500Name("O=DOP,CN=api-gateway"), cleServeur.getPublic());
        modeleServeur.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
        modeleServeur.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature));
        modeleServeur.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(KeyPurposeId.id_kp_serverAuth));
        modeleServeur.addExtension(Extension.subjectAlternativeName, false, new GeneralNames(new GeneralName[] {
            new GeneralName(GeneralName.dNSName, "api-gateway"),
            new GeneralName(GeneralName.dNSName, "localhost"),
            new GeneralName(GeneralName.iPAddress, "127.0.0.1")}));
        X509Certificate serveur = signer(modeleServeur, cleAutorite);

        Path certificat = ecrirePem("gateway.crt", "CERTIFICATE", serveur.getEncoded());
        Path cle = ecrirePem("gateway.key", "PRIVATE KEY", cleServeur.getPrivate().getEncoded());
        registre.add("TLS_CERTIFICAT", () -> certificat.toUri().toString());
        registre.add("TLS_CLE", () -> cle.toUri().toString());
    }

    @AfterAll
    static void nettoyer() throws IOException {
        try (var fichiers = Files.list(dossier)) {
            for (Path f : fichiers.toList()) Files.delete(f);
        }
        Files.delete(dossier);
    }

    @Test
    void repondEnTls13AvecLAutoriteDeTest() throws Exception {
        HttpResponse<String> reponse = info(client(confianceAutoriteDeTest(), "TLSv1.3"), "https");

        assertThat(reponse.statusCode()).isEqualTo(200);
        assertThat(reponse.sslSession()).map(SSLSession::getProtocol).contains("TLSv1.3");
    }

    @Test
    void refuseTls12() throws Exception {
        HttpClient client = client(confianceAutoriteDeTest(), "TLSv1.2");

        assertThatThrownBy(() -> info(client, "https")).isInstanceOf(SSLHandshakeException.class);
    }

    @Test
    void neRepondPasEnHttpClair() {
        HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5)).build();

        assertThatThrownBy(() -> info(client, "http")).isInstanceOf(IOException.class);
    }

    @Test
    void unClientQuiNeConnaitPasLAutoriteRefuseLaConnexion() throws Exception {
        // Magasin de confiance par défaut du JDK : l'autorité de test n'y figure pas.
        HttpClient client = client(SSLContext.getDefault(), "TLSv1.3");

        assertThatThrownBy(() -> info(client, "https")).isInstanceOf(SSLHandshakeException.class);
    }

    private HttpResponse<String> info(HttpClient client, String schema) throws IOException, InterruptedException {
        HttpRequest requete = HttpRequest.newBuilder(URI.create(schema + "://localhost:" + port + "/actuator/info"))
            .timeout(Duration.ofSeconds(10)).build();
        return client.send(requete, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpClient client(SSLContext contexte, String protocole) {
        SSLParameters parametres = new SSLParameters();
        parametres.setProtocols(new String[] {protocole});
        return HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).sslContext(contexte)
            .sslParameters(parametres).connectTimeout(Duration.ofSeconds(5)).build();
    }

    private static SSLContext confianceAutoriteDeTest() throws GeneralSecurityException, IOException {
        KeyStore magasin = KeyStore.getInstance(KeyStore.getDefaultType());
        magasin.load(null, null);
        magasin.setCertificateEntry("dop-autorite-de-test", autorite);
        TrustManagerFactory confiance = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        confiance.init(magasin);
        SSLContext contexte = SSLContext.getInstance("TLS");
        contexte.init(null, confiance.getTrustManagers(), new SecureRandom());
        return contexte;
    }

    private static KeyPair paireEc() throws GeneralSecurityException {
        KeyPairGenerator generateur = KeyPairGenerator.getInstance("EC");
        generateur.initialize(new ECGenParameterSpec("secp256r1"));
        return generateur.generateKeyPair();
    }

    private static BigInteger serie() {
        return new BigInteger(127, new SecureRandom());
    }

    private static X509Certificate signer(X509v3CertificateBuilder modele, KeyPair signataire)
            throws GeneralSecurityException {
        try {
            return new JcaX509CertificateConverter().getCertificate(
                modele.build(new JcaContentSignerBuilder("SHA256withECDSA").build(signataire.getPrivate())));
        } catch (OperatorCreationException e) {
            throw new GeneralSecurityException(e);
        }
    }

    private static Path ecrirePem(String nom, String type, byte[] der) throws IOException {
        String pem = "-----BEGIN " + type + "-----\n"
            + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der)
            + "\n-----END " + type + "-----\n";
        return Files.writeString(dossier.resolve(nom), pem, StandardCharsets.US_ASCII);
    }
}
