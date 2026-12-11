package ma.ensa.dop.discovery;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.netflix.eureka.server.EnableEurekaServer;

/**
 * S61 - Annuaire des services (Eureka). Chaque service s'y inscrit au démarrage sous son nom
 * ({@code spring.application.name}) et y renouvelle son bail toutes les 10 s ; la gateway y lit l'adresse des
 * services ({@code lb://nom-du-service}). Joignable seulement sur le réseau isolé des services, protégé par HTTP Basic.
 */
@SpringBootApplication
@EnableEurekaServer
public class DiscoveryServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(DiscoveryServiceApplication.class, args);
    }
}
