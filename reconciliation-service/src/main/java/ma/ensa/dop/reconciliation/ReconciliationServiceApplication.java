package ma.ensa.dop.reconciliation;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * S31 - Rapprochement des déclarations déposées avec les administrations (DGI, ANCFCC, NARSA), simulées par des
 * données de test : à chaque dépôt, compare la déclaration à ce qu'elles connaissent de l'agent et envoie les écarts
 * à workflow-service. Sans base de données : rien n'est gardé ici. Démonstrateur académique, données fictives.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class ReconciliationServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(ReconciliationServiceApplication.class, args);
    }
}
