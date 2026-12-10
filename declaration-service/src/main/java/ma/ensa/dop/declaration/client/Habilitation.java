package ma.ensa.dop.declaration.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * S70 - Réponse de assujettis-service (GET /assujettis/me/verification) utile au dépôt : l'agent figure-t-il sur
 * une liste validée, dans quelle catégorie (S69) et pour quelle juridiction (S25) ?
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Habilitation(boolean assujetti, boolean depotAutorise, String categorie, String ressort) {}
