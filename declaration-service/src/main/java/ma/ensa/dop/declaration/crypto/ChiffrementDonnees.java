package ma.ensa.dop.declaration.crypto;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * S53 (DODP-67) - Chiffrement AES-256-GCM des données sensibles d'une déclaration au repos.
 *
 * Format stocké : "v1:" + Base64(IV 12 octets || chiffré || tag 16 octets).
 * - IV aléatoire à chaque écriture : deux valeurs identiques donnent deux chiffrés différents ;
 * - GCM authentifie le chiffré : une valeur modifiée en base est détectée à la lecture ;
 * - le préfixe de version permettra une rotation de clé sans casser les données existantes.
 *
 * La clé (32 octets en Base64) vient de DECLARATION_ENCRYPTION_KEY : jamais dans le dépôt.
 * Sans clé valide, le service refuse de démarrer.
 */
@Component
public class ChiffrementDonnees {
    static final String VERSION = "v1:";
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;
    private static final String CLE_INVALIDE =
        "DECLARATION_ENCRYPTION_KEY manquante ou invalide (32 octets en Base64, ex. : openssl rand -base64 32)";

    private final SecretKeySpec cle;
    private final SecureRandom random = new SecureRandom();

    public ChiffrementDonnees(@Value("${dop.data.encryption-key:}") String cleBase64) {
        byte[] k;
        try {
            k = cleBase64 == null || cleBase64.isBlank() ? new byte[0] : Base64.getDecoder().decode(cleBase64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(CLE_INVALIDE, e);
        }
        if (k.length != 32) throw new IllegalStateException(CLE_INVALIDE);
        this.cle = new SecretKeySpec(k, "AES");
    }

    public String chiffrer(String clair) {
        if (clair == null) return null;
        try {
            byte[] iv = new byte[IV_LEN];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, cle, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ct = c.doFinal(clair.getBytes(StandardCharsets.UTF_8));
            return VERSION + Base64.getEncoder().encodeToString(
                ByteBuffer.allocate(iv.length + ct.length).put(iv).put(ct).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Chiffrement impossible", e);
        }
    }

    public String dechiffrer(String stocke) {
        if (stocke == null) return null;
        if (!stocke.startsWith(VERSION)) throw new IllegalStateException("Donnée chiffrée illisible (version inconnue)");
        try {
            byte[] tout = Base64.getDecoder().decode(stocke.substring(VERSION.length()));
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, cle, new GCMParameterSpec(TAG_BITS, tout, 0, IV_LEN));
            return new String(c.doFinal(tout, IV_LEN, tout.length - IV_LEN), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // Jamais la valeur dans le message : on signale seulement qu'elle est illisible ou altérée.
            throw new IllegalStateException("Donnée chiffrée illisible ou altérée", e);
        }
    }
}
