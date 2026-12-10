package ma.ensa.dop.commons.test;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/**
 * Horloge de test réglable : fait passer 60 jours en une ligne (délais de réponse, mises en demeure, rappels S37).
 * Partagée par les services (test-jar de dop-commons) ; à importer dans un test avec {@code @Import(HorlogeReglable.Config.class)}.
 */
public class HorlogeReglable extends Clock {
    public static final Instant DEPART = Instant.parse("2026-12-10T10:00:00Z");
    public static final ZoneId MAROC = ZoneId.of("Africa/Casablanca");

    private volatile Instant maintenant;
    private final ZoneId zone;

    public HorlogeReglable(Instant depart, ZoneId zone) {
        this.maintenant = depart;
        this.zone = zone;
    }

    public void regler(Instant instant) { this.maintenant = instant; }
    public void avancer(Duration duree) { this.maintenant = maintenant.plus(duree); }

    @Override public ZoneId getZone() { return zone; }
    @Override public Clock withZone(ZoneId autre) { return new HorlogeReglable(maintenant, autre); }
    @Override public Instant instant() { return maintenant; }

    /** À importer dans un test (@Import) : remplace l'horloge système du service. */
    @TestConfiguration
    public static class Config {
        @Bean
        @Primary
        HorlogeReglable horlogeReglable() { return new HorlogeReglable(DEPART, MAROC); }
    }
}
