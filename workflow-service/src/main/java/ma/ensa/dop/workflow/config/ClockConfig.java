package ma.ensa.dop.workflow.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/** Horloge injectable (remplaçable par une horloge fixe dans les tests : délais de 60 jours, mises en demeure). */
@Configuration
public class ClockConfig {
    @Bean
    Clock clock() { return Clock.system(ZoneId.of("Africa/Casablanca")); }
}
