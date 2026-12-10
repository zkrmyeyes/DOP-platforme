package ma.ensa.dop.document.recepisse;

import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * S24 - Origine de la clé de signature des récépissés.
 * <ul>
 *   <li>RECEPISSE_KEYSTORE_BASE64 + RECEPISSE_KEYSTORE_PASSWORD : keystore PKCS#12 fourni (certificat stable,
 *       voir scripts/generer-certificat-recepisse.sh) ; jamais dans le dépôt.</li>
 *   <li>Sinon : certificat auto-signé ÉPHÉMÈRE généré au démarrage. Chaque récépissé reste vérifiable (le
 *       certificat est inclus dans la signature) mais il change à chaque redémarrage : démonstrateur uniquement.</li>
 * </ul>
 */
@Configuration
public class FournisseurCleSignature {
    private static final Logger log = LoggerFactory.getLogger(FournisseurCleSignature.class);
    static final String SUJET_EPHEMERE =
        "CN=DOP demonstrateur - signature des recepisses, OU=document-service, O=Demonstrateur academique DOP, C=MA";

    @Bean
    CleSignature cleSignature(@Value("${dop.recepisse.keystore:}") String keystoreBase64,
                              @Value("${dop.recepisse.keystore-password:}") String motDePasse,
                              Clock clock) {
        CleSignature cle = keystoreBase64.isBlank() ? autoSignee(clock) : depuisKeystore(keystoreBase64, motDePasse, clock);
        if (cle.ephemere())
            log.warn("Récépissés : aucun keystore fourni (RECEPISSE_KEYSTORE_BASE64), certificat auto-signé éphémère "
                + "généré au démarrage. Acceptable pour le démonstrateur uniquement.");
        log.info("Récépissés signés par « {} », certificat SHA-256 {}, valable jusqu'au {}",
            cle.signataire(), cle.empreinteCertificat(), cle.certificat().getNotAfter().toInstant());
        return cle;
    }

    /** Charge la première clé privée (avec sa chaîne) d'un keystore PKCS#12 encodé en Base64. */
    static CleSignature depuisKeystore(String keystoreBase64, String motDePasse, Clock clock) {
        char[] mdp = motDePasse.toCharArray();
        try {
            KeyStore ks = KeyStore.getInstance("PKCS12");
            // Les retours à la ligne (sortie de "base64" sans -w0) sont tolérés, tout autre caractère est refusé.
            ks.load(new ByteArrayInputStream(Base64.getDecoder().decode(keystoreBase64.replaceAll("\\s", ""))), mdp);
            for (String alias : Collections.list(ks.aliases())) {
                if (!ks.isKeyEntry(alias)) continue;
                Certificate[] chaine = ks.getCertificateChain(alias);
                if (chaine == null || chaine.length == 0) continue;
                List<X509Certificate> certificats = new ArrayList<>();
                for (Certificate c : chaine) certificats.add((X509Certificate) c);
                verifierValidite(certificats.get(0), clock);
                return new CleSignature((PrivateKey) ks.getKey(alias, mdp), certificats, false);
            }
            throw new IllegalStateException("RECEPISSE_KEYSTORE_BASE64 ne contient aucune clé privée avec son certificat");
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("RECEPISSE_KEYSTORE_BASE64 n'est pas du Base64 valide", e);
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Keystore des récépissés illisible : fichier PKCS#12 ou mot de passe "
                + "(RECEPISSE_KEYSTORE_PASSWORD) incorrect", e);
        }
    }

    private static void verifierValidite(X509Certificate certificat, Clock clock) {
        try {
            certificat.checkValidity(Date.from(clock.instant()));
        } catch (CertificateExpiredException | CertificateNotYetValidException e) {
            throw new IllegalStateException("Le certificat de signature des récépissés n'est pas valide à cette date : "
                + certificat.getNotBefore().toInstant() + " - " + certificat.getNotAfter().toInstant(), e);
        }
    }

    /** RSA 3072, SHA-256, 2 ans, usage "signature numérique + non-répudiation". */
    static CleSignature autoSignee(Clock clock) {
        try {
            KeyPairGenerator generateur = KeyPairGenerator.getInstance("RSA");
            generateur.initialize(3072);
            KeyPair paire = generateur.generateKeyPair();
            X500Name sujet = new X500Name(SUJET_EPHEMERE);
            Instant debut = clock.instant().minus(Duration.ofHours(1));
            X509v3CertificateBuilder modele = new JcaX509v3CertificateBuilder(sujet, new BigInteger(64, new SecureRandom()),
                Date.from(debut), Date.from(debut.plus(Duration.ofDays(730))), sujet, paire.getPublic());
            modele.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
            modele.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature | KeyUsage.nonRepudiation));
            modele.addExtension(Extension.subjectKeyIdentifier, false,
                new JcaX509ExtensionUtils().createSubjectKeyIdentifier(paire.getPublic()));
            X509Certificate certificat = new JcaX509CertificateConverter()
                .getCertificate(modele.build(new JcaContentSignerBuilder("SHA256withRSA").build(paire.getPrivate())));
            return new CleSignature(paire.getPrivate(), List.of(certificat), true);
        } catch (GeneralSecurityException | OperatorCreationException | IOException e) {
            throw new IllegalStateException("Génération du certificat de signature des récépissés impossible", e);
        }
    }
}
