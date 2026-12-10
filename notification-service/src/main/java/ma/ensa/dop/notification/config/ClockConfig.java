package ma.ensa.dop.notification.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/** Horloge injectable ; les dates des messages sont écrites à l'heure du Maroc. */
@Configuration
public class ClockConfig {
    @Bean
    Clock clock() { return Clock.system(ZoneId.of("Africa/Casablanca")); }
}
