package ma.ensa.dop.declaration.dto;

import java.math.BigDecimal;
import java.util.List;

/** S17 - Section "revenus" d'une déclaration : l'année concernée, le détail et le total. */
public record RevenusResponse(Integer annee, List<RevenuResponse> revenus, BigDecimal total) {}
