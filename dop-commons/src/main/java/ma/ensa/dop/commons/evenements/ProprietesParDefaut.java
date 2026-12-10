package ma.ensa.dop.commons.evenements;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

/**
 * Valeurs par défaut imposées par dop-commons (surchargeables par le service) :
 * - accusés de réception du broker, indispensables au relais pour ne retirer que les événements confirmés ;
 * - l'indisponibilité de RabbitMQ ne rend pas le service "DOWN" : la table d'envoi absorbe la panne (S58).
 */
public class ProprietesParDefaut implements EnvironmentPostProcessor {
    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        environment.getPropertySources().addLast(new MapPropertySource("dop-commons-defauts", Map.of(
            "spring.rabbitmq.publisher-confirm-type", "simple",
            "management.health.rabbit.enabled", "false")));
    }
}
