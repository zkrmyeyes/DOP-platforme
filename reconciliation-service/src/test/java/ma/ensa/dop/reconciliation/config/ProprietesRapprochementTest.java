package ma.ensa.dop.reconciliation.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/** S31 - Sans mot de passe de compte de service (ou trop court), reconciliation-service refuse de démarrer. */
class ProprietesRapprochementTest {
    private final ApplicationContextRunner contexte = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
        .withUserConfiguration(Activation.class)
        .withPropertyValues(
            "dop.rapprochement.assujettis-url=http://assujettis-service:8082/",
            "dop.rapprochement.declaration-url=http://declaration-service:8083",
            "dop.rapprochement.workflow-url=http://workflow-service:8085",
            "dop.rapprochement.scoring-url=http://scoring-service:8090/",
            "dop.rapprochement.compte=reconciliation-service");

    @EnableConfigurationProperties(ProprietesRapprochement.class)
    static class Activation { }

    @Test void the_service_refuses_to_start_without_a_long_enough_password() {
        contexte.run(c -> assertThat(c).hasFailed());
        contexte.withPropertyValues("dop.rapprochement.password=").run(c -> assertThat(c).hasFailed());
        contexte.withPropertyValues("dop.rapprochement.password=trop-court").run(c -> assertThat(c).hasFailed());
        contexte.withPropertyValues("dop.rapprochement.password=un-mot-de-passe-assez-long",
            "dop.rapprochement.workflow-url=workflow-service:8085").run(c -> assertThat(c).hasFailed());
        contexte.withPropertyValues("dop.rapprochement.password=un-mot-de-passe-assez-long",
            "dop.rapprochement.scoring-url=").run(c -> assertThat(c).hasFailed());
    }

    @Test void urls_lose_their_trailing_slash_and_the_password_never_shows() {
        contexte.withPropertyValues("dop.rapprochement.password=un-mot-de-passe-assez-long").run(c -> {
            assertThat(c).hasNotFailed();
            ProprietesRapprochement p = c.getBean(ProprietesRapprochement.class);
            assertThat(p.assujettisUrl()).isEqualTo("http://assujettis-service:8082");
            assertThat(p.scoringUrl()).isEqualTo("http://scoring-service:8090");
            assertThat(p.toString()).contains("password=***").doesNotContain("un-mot-de-passe");
        });
    }
}
