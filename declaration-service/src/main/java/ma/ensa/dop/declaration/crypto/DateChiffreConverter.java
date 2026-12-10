package ma.ensa.dop.declaration.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/** S53 - Date (ex. date de naissance) stockée chiffrée : la base ne voit qu'un texte opaque. */
@Component
@Converter
public class DateChiffreConverter implements AttributeConverter<LocalDate, String> {
    private final ChiffrementDonnees chiffrement;

    public DateChiffreConverter(ChiffrementDonnees chiffrement) { this.chiffrement = chiffrement; }

    @Override public String convertToDatabaseColumn(LocalDate date) {
        return date == null ? null : chiffrement.chiffrer(date.toString());
    }
    @Override public LocalDate convertToEntityAttribute(String stocke) {
        return stocke == null ? null : LocalDate.parse(chiffrement.dechiffrer(stocke));
    }
}
