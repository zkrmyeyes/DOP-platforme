package ma.ensa.dop.commons.evenements;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * S62 - Point d'entrée unique pour émettre un événement. L'événement est seulement ÉCRIT dans la table
 * d'envoi : appelé dans une transaction métier, il est validé ou annulé avec elle (pas d'événement fantôme).
 */
public class PublicateurEvenements {
    private final EvenementSortantRepository depot;
    private final ObjectMapper json;

    public PublicateurEvenements(EvenementSortantRepository depot, ObjectMapper json) {
        this.depot = depot;
        this.json = json;
    }

    @Transactional
    public void publier(String cleRoutage, Object contenu) {
        try {
            depot.save(new EvenementSortant(UUID.randomUUID().toString(), cleRoutage,
                json.writeValueAsString(contenu), Instant.now()));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Événement non sérialisable en JSON : " + cleRoutage, e);
        }
    }
}
