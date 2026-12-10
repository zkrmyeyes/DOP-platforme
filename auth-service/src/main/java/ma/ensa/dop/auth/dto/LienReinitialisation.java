package ma.ensa.dop.auth.dto;

import java.time.Instant;

/**
 * S68 - Annonce "compte.reinitialisation.demandee" : notification-service envoie le lien par courriel.
 * Le jeton en clair ne quitte auth-service que par cette annonce, sur le réseau interne ; il n'est jamais journalisé.
 */
public record LienReinitialisation(String email, String jeton, Instant expireLe) {
    @Override
    public String toString() { return "LienReinitialisation[***]"; }
}
