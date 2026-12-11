package ma.ensa.dop.reconciliation.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * S31 - Services appelés (réseau interne, points d'entrée /interne/**) et compte de service de reconciliation-service ;
 * S34 : scoring-service (score de risque), appelé avec le même compte.
 * Le mot de passe vient de l'environnement (RECONCILIATION_SERVICE_PASSWORD, fichier .env jamais versionné) : sans
 * lui, ou trop court, le service refuse de démarrer. Les mêmes valeurs sont déclarées chez les services appelés
 * (dop.interne.comptes.reconciliation-service.password).
 */
@Validated
@ConfigurationProperties(prefix = "dop.rapprochement")
public record ProprietesRapprochement(
    @NotBlank @Pattern(regexp = "https?://[^\\s]+") String assujettisUrl,
    @NotBlank @Pattern(regexp = "https?://[^\\s]+") String declarationUrl,
    @NotBlank @Pattern(regexp = "https?://[^\\s]+") String workflowUrl,
    @NotBlank @Pattern(regexp = "https?://[^\\s]+") String scoringUrl,
    @NotBlank String compte,
    @NotBlank @Size(min = 16, max = 72, message = "16 à 72 caractères (RECONCILIATION_SERVICE_PASSWORD, voir .env.example)")
    String password) {

    public ProprietesRapprochement {
        assujettisUrl = sansBarreFinale(assujettisUrl);
        declarationUrl = sansBarreFinale(declarationUrl);
        workflowUrl = sansBarreFinale(workflowUrl);
        scoringUrl = sansBarreFinale(scoringUrl);
    }

    private static String sansBarreFinale(String url) {
        return url == null ? null : url.replaceAll("/+$", "");
    }

    @Override
    public String toString() {
        return "ProprietesRapprochement[assujettisUrl=" + assujettisUrl + ", declarationUrl=" + declarationUrl
            + ", workflowUrl=" + workflowUrl + ", scoringUrl=" + scoringUrl + ", compte=" + compte + ", password=***]";
    }
}
