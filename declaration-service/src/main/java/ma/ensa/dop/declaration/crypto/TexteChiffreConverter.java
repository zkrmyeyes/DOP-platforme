package ma.ensa.dop.declaration.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.stereotype.Component;

/** S53 - Colonne texte chiffrée en AES-256-GCM (à poser avec @Convert sur l'attribut). */
@Component
@Converter
public class TexteChiffreConverter implements AttributeConverter<String, String> {
    private final ChiffrementDonnees chiffrement;

    public TexteChiffreConverter(ChiffrementDonnees chiffrement) { this.chiffrement = chiffrement; }

    @Override public String convertToDatabaseColumn(String clair) { return chiffrement.chiffrer(clair); }
    @Override public String convertToEntityAttribute(String stocke) { return chiffrement.dechiffrer(stocke); }
}
