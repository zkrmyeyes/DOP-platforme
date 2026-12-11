package ma.ensa.dop.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * S61 - Côté service : un client de configuration démarré comme dans docker compose (SPRING_CONFIG_IMPORT, compte
 * « config », échec immédiat si la configuration manque) reçoit config-repo/, qui prime sur son application.yml, et
 * résout lui-même les ${VARIABLES} dans son propre environnement.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ClientDeConfigurationTests {
    @LocalServerPort int port;
    @Value("${CONFIG_SERVER_PASSWORD}") String motDePasse;

    /**
     * Service minimal : seul son environnement compte ici (aucune autoconfiguration, aucun serveur web). Sans
     * annotation : une classe @Configuration imbriquée deviendrait la configuration du test lui-même.
     */
    static class ServiceEssai {
    }

    private ConfigurableApplicationContext demarrerService(String motDePasseConfig) {
        return new SpringApplicationBuilder(ServiceEssai.class)
            .web(WebApplicationType.NONE)
            .run("--spring.config.name=service-essai",           // son application.yml : service-essai.yml (tests)
                "--spring.config.import=configserver:http://localhost:" + port,
                "--spring.cloud.config.enabled=true",
                "--spring.cloud.config.username=config",
                "--spring.cloud.config.password=" + motDePasseConfig,
                "--spring.cloud.config.fail-fast=true",
                "--EUREKA_PASSWORD=mot-de-passe-du-client");
    }

    @Test void the_central_configuration_overrides_the_local_one_and_the_client_resolves_its_variables() {
        try (ConfigurableApplicationContext service = demarrerService(motDePasse)) {
            Environment env = service.getEnvironment();
            // config-repo/declaration-service.yml et application.yml priment sur service-essai.yml
            assertThat(env.getProperty("spring.datasource.url")).isEqualTo("jdbc:postgresql://postgres:5432/declaration");
            assertThat(env.getProperty("eureka.client.enabled")).isEqualTo("true");
            assertThat(env.getProperty("spring.rabbitmq.host")).isEqualTo("rabbitmq");
            // ce que config-repo ne définit pas reste celui du service
            assertThat(env.getProperty("dop.reglage-local")).isEqualTo("garde");
            // les variables sont résolues par le service, avec son environnement à lui
            assertThat(env.getProperty("eureka.client.service-url.defaultZone"))
                .isEqualTo("http://eureka:mot-de-passe-du-client@discovery-service:8761/eureka/");
            assertThat(env.getProperty("eureka.instance.hostname")).isEqualTo("declaration-service");
            assertThat(env.getProperty("eureka.instance.instance-id")).isEqualTo("declaration-service:8083");
        }
    }

    @Test void without_the_right_password_the_service_refuses_to_start() {
        assertThatThrownBy(() -> demarrerService("mauvais-mot-de-passe").close())
            .hasStackTraceContaining("401");
    }
}
