package ma.ensa.dop.declaration.dto;

import java.math.BigDecimal;
import java.util.List;

/** S16 - Section "biens mobiliers" d'une déclaration : le détail et la valeur totale estimée. */
public record BiensMobiliersResponse(List<BienMobilierResponse> biens, BigDecimal total) {}
