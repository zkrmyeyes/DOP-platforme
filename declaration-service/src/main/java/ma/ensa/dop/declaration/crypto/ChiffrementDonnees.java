package ma.ensa.dop.declaration.crypto;

import ma.ensa.dop.commons.crypto.ChiffrementAesGcm;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * S53 (DODP-67) - Chiffrement AES-256-GCM des données sensibles d'une déclaration au repos.
 * Algorithme et format partagés dans dop-commons ({@link ChiffrementAesGcm}) : "v1:" + Base64(IV || chiffré || tag).
 *
 * La clé (32 octets en Base64) vient de DECLARATION_ENCRYPTION_KEY : jamais dans le dépôt.
 * Sans clé valide, le service refuse de démarrer.
 */
@Component
public class ChiffrementDonnees extends ChiffrementAesGcm {

    public ChiffrementDonnees(@Value("${dop.data.encryption-key:}") String cleBase64) {
        super(cleBase64, "DECLARATION_ENCRYPTION_KEY");
    }
}
