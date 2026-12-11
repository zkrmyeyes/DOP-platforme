package ma.ensa.dop.config;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.config.server.EnableConfigServer;

/**
 * S61 - Configuration centralisée (Spring Cloud Config). Sert à chaque service, au démarrage, le dossier versionné
 * {@code config-repo/} : {@code application.yml} (commun) puis {@code <nom-du-service>.yml}. Ce dossier ne contient
 * aucun secret : mots de passe et clés y restent des {@code ${VARIABLES}} que chaque service résout dans son propre
 * environnement (fichier .env, jamais versionné). Le serveur ne les connaît donc pas et ne peut pas les divulguer.
 */
@SpringBootApplication
@EnableConfigServer
public class ConfigServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(ConfigServiceApplication.class, args);
    }
}
