package ma.ensa.dop.declaration.client;

import ma.ensa.dop.declaration.exception.ServiceIndisponibleException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

/** Appel HTTP à assujettis-service (réseau interne), en relayant le jeton et l'IP du client (journal S67). */
@Component
public class AssujettisHttpClient implements AssujettisClient {
    private final RestClient http;

    public AssujettisHttpClient(RestClient.Builder builder,
                                @Value("${dop.services.assujettis-url:http://localhost:8082}") String url) {
        SimpleClientHttpRequestFactory delais = new SimpleClientHttpRequestFactory();
        delais.setConnectTimeout(Duration.ofSeconds(3));
        delais.setReadTimeout(Duration.ofSeconds(5));
        this.http = builder.baseUrl(url).requestFactory(delais).build();
    }

    @Override
    public Habilitation verifier(String jetonUtilisateur, String ipClient) {
        try {
            Habilitation h = http.get().uri("/assujettis/me/verification")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jetonUtilisateur)
                .headers(en -> { if (ipClient != null) en.set("X-Real-IP", ipClient); })
                .retrieve().body(Habilitation.class);
            if (h == null) throw new ServiceIndisponibleException("assujettis-service : réponse vide");
            return h;
        } catch (RestClientException e) {
            throw new ServiceIndisponibleException("assujettis-service injoignable ou en erreur");
        }
    }
}
