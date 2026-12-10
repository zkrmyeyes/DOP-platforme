package ma.ensa.dop.workflow.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import ma.ensa.dop.commons.crypto.ChiffrementAesGcm;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Colonne texte chiffrée en AES-256-GCM (motifs, observations, réponses) : la base ne voit qu'un texte opaque.
 * La clé vient de WORKFLOW_ENCRYPTION_KEY ; sans clé valide, le service refuse de démarrer.
 */
@Component
@Converter
public class TexteChiffreConverter implements AttributeConverter<String, String> {
    private final ChiffrementAesGcm chiffrement;

    public TexteChiffreConverter(@Value("${dop.workflow.encryption-key:}") String cleBase64) {
        this.chiffrement = new ChiffrementAesGcm(cleBase64, "WORKFLOW_ENCRYPTION_KEY");
    }

    @Override public String convertToDatabaseColumn(String clair) { return chiffrement.chiffrer(clair); }
    @Override public String convertToEntityAttribute(String stocke) { return chiffrement.dechiffrer(stocke); }
}
