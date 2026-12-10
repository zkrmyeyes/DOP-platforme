package ma.ensa.dop.document.client;

import ma.ensa.dop.document.exception.ServiceIndisponibleException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.Optional;

/** Appel HTTP à declaration-service (réseau interne), en relayant le jeton et l'IP du client (journal S67). */
@Component
public class DeclarationsHttpClient implements DeclarationsClient {
    private final RestClient http;

    public DeclarationsHttpClient(RestClient.Builder builder,
                                  @Value("${dop.services.declaration-url:http://localhost:8083}") String url) {
        SimpleClientHttpRequestFactory delais = new SimpleClientHttpRequestFactory();
        delais.setConnectTimeout(Duration.ofSeconds(3));
        delais.setReadTimeout(Duration.ofSeconds(5));
        this.http = builder.baseUrl(url).requestFactory(delais).build();
    }

    @Override
    public Optional<DeclarationResume> trouver(long declarationId, String jetonUtilisateur, String ipClient) {
        return lire("/declarations/{id}", declarationId, jetonUtilisateur, ipClient, DeclarationResume.class);
    }

    @Override
    public Optional<String> declarantEnExamen(long declarationId, String jetonMagistrat, String ipClient) {
        return lire("/declarations/examen/{id}", declarationId, jetonMagistrat, ipClient, DeclarationExamen.class)
            .map(DeclarationExamen::declarantEmail);
    }

    /** Seul le champ utile de la vue d'examen est lu : les sections de la déclaration ne sont pas désérialisées. */
    record DeclarationExamen(String declarantEmail) {}

    private <T> Optional<T> lire(String chemin, long declarationId, String jeton, String ipClient, Class<T> type) {
        try {
            return Optional.ofNullable(http.get().uri(chemin, declarationId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton)
                .headers(h -> { if (ipClient != null) h.set("X-Real-IP", ipClient); })
                .retrieve().body(type));
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND || e.getStatusCode() == HttpStatus.FORBIDDEN) return Optional.empty();
            throw new ServiceIndisponibleException("declaration-service a répondu " + e.getStatusCode().value());
        } catch (RestClientException e) {
            throw new ServiceIndisponibleException("declaration-service injoignable");
        }
    }
}
