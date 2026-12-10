package ma.ensa.dop.declaration.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** S53 - Montant (BigDecimal) stocké chiffré : la base ne voit qu'un texte opaque. */
@Component
@Converter
public class MontantChiffreConverter implements AttributeConverter<BigDecimal, String> {
    private final ChiffrementDonnees chiffrement;

    public MontantChiffreConverter(ChiffrementDonnees chiffrement) { this.chiffrement = chiffrement; }

    @Override public String convertToDatabaseColumn(BigDecimal montant) {
        return montant == null ? null : chiffrement.chiffrer(montant.toPlainString());
    }
    @Override public BigDecimal convertToEntityAttribute(String stocke) {
        return stocke == null ? null : new BigDecimal(chiffrement.dechiffrer(stocke));
    }
}
