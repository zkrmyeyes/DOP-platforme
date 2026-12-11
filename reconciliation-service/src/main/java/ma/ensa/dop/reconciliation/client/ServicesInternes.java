package ma.ensa.dop.reconciliation.client;

import ma.ensa.dop.reconciliation.config.ProprietesRapprochement;
import ma.ensa.dop.reconciliation.risque.Indicateurs;
import ma.ensa.dop.reconciliation.risque.Risque;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.Map;
import java.util.function.Supplier;

/**
 * S31 - Appels aux points d'entrée internes des autres services (compte de service, HTTP Basic, réseau interne) :
 * identité de l'agent (assujettis-service), contenu de la déclaration (declaration-service), score de risque
 * (scoring-service, S34), dépôt du résultat (workflow-service). Une réponse 404, 400 ou 422 est définitive
 * (RefusDefinitifException) ; toute autre erreur (service arrêté, 5xx, délai dépassé) est renvoyée telle quelle pour
 * que le dépôt soit retenté plus tard.
 */
@Component
public class ServicesInternes {
    private final RestClient client;
    private final ProprietesRapprochement services;

    public ServicesInternes(RestClient clientInterne, ProprietesRapprochement services) {
        this.client = clientInterne;
        this.services = services;
    }

    public IdentiteAgent identite(String email) {
        return appeler("Identité de l'agent", () -> client.post()
            .uri(services.assujettisUrl() + "/interne/assujettis/identite")
            .contentType(MediaType.APPLICATION_JSON)
            .body(Map.of("email", email))
            .retrieve()
            .body(IdentiteAgent.class));
    }

    public ContenuDeclaration contenu(long declarationId) {
        return appeler("Contenu de la déclaration", () -> client.get()
            .uri(services.declarationUrl() + "/interne/declarations/{id}/rapprochement", declarationId)
            .retrieve()
            .body(ContenuDeclaration.class));
    }

    /** S34 - Score de risque de la déclaration, à partir de ses seuls indicateurs (aucune donnée nominative). */
    public Risque score(Indicateurs indicateurs) {
        Risque risque = appeler("Score de risque", () -> client.post()
            .uri(services.scoringUrl() + "/interne/score")
            .contentType(MediaType.APPLICATION_JSON)
            .body(indicateurs)
            .retrieve()
            .body(Risque.class));
        if (risque.score() == null || risque.score() < 0 || risque.score() > 100 || risque.niveau() == null)
            throw new RefusDefinitifException("Score de risque : réponse invalide");
        return risque;
    }

    public void deposer(ResultatRapprochement resultat) {
        appeler("Dépôt du résultat", () -> client.post()
            .uri(services.workflowUrl() + "/interne/rapprochements")
            .contentType(MediaType.APPLICATION_JSON)
            .body(resultat)
            .retrieve()
            .toBodilessEntity());
    }

    private static <T> T appeler(String quoi, Supplier<T> appel) {
        T reponse;
        try {
            reponse = appel.get();
        } catch (HttpClientErrorException.NotFound | HttpClientErrorException.BadRequest
                 | HttpClientErrorException.UnprocessableEntity e) {
            throw new RefusDefinitifException(quoi + " : refusé (HTTP " + e.getStatusCode().value() + ")");
        }
        if (reponse == null) throw new RefusDefinitifException(quoi + " : réponse vide");
        return reponse;
    }
}
