package ma.ensa.dop.document.crypto;

import ma.ensa.dop.document.exception.FichierAltereException;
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
 * S23 - Chiffrement des fichiers au repos en AES-256-GCM (confidentialité + intégrité).
 * Format : 1 octet de version (0x01) || IV 12 octets || texte chiffré + tag 16 octets.
 * Le contexte (ex. "piece:<uuid>") est lié au chiffré (AAD) : un fichier recopié sur une autre fiche
 * ne se déchiffre pas. Clé : DOCUMENT_ENCRYPTION_KEY (32 octets en Base64), propre à ce service.
 */
@Component
public class ChiffrementFichiers {
    private static final byte VERSION = 0x01;
    private static final int IV = 12;
    private static final int TAG_BITS = 128;
    private final SecretKeySpec cle;
    private final SecureRandom aleatoire = new SecureRandom();

    public ChiffrementFichiers(@Value("${dop.document.encryption-key:}") String cleBase64) {
        byte[] octets;
        try {
            octets = Base64.getDecoder().decode(cleBase64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("DOCUMENT_ENCRYPTION_KEY n'est pas du Base64 valide", e);
        }
        if (octets.length != 32)
            throw new IllegalStateException("DOCUMENT_ENCRYPTION_KEY manquante ou invalide : 32 octets en Base64 attendus "
                + "(openssl rand -base64 32)");
        this.cle = new SecretKeySpec(octets, "AES");
    }

    public byte[] chiffrer(byte[] clair, String contexte) {
        try {
            byte[] iv = new byte[IV];
            aleatoire.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, cle, new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(contexte.getBytes(StandardCharsets.UTF_8));
            byte[] chiffre = c.doFinal(clair);
            return ByteBuffer.allocate(1 + IV + chiffre.length).put(VERSION).put(iv).put(chiffre).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Chiffrement impossible", e);
        }
    }

    /** Échoue (exception) si le fichier a été altéré, ou s'il appartient à un autre contexte. */
    public byte[] dechiffrer(byte[] stocke, String contexte) {
        if (stocke.length < 1 + IV + TAG_BITS / 8 || stocke[0] != VERSION)
            throw new FichierAltereException(new IllegalStateException("Format de fichier chiffré inconnu"));
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, cle, new GCMParameterSpec(TAG_BITS, stocke, 1, IV));
            c.updateAAD(contexte.getBytes(StandardCharsets.UTF_8));
            return c.doFinal(stocke, 1 + IV, stocke.length - 1 - IV);
        } catch (GeneralSecurityException e) {
            throw new FichierAltereException(e);                      // tag GCM invalide : altération ou mauvaise clé
        }
    }

    /** Petits textes (noms de fichiers) : même chiffrement, encodé en Base64 pour une colonne texte. */
    public String chiffrerTexte(String clair, String contexte) {
        return Base64.getEncoder().encodeToString(chiffrer(clair.getBytes(StandardCharsets.UTF_8), contexte));
    }

    public String dechiffrerTexte(String stocke, String contexte) {
        return new String(dechiffrer(Base64.getDecoder().decode(stocke), contexte), StandardCharsets.UTF_8);
    }
}
