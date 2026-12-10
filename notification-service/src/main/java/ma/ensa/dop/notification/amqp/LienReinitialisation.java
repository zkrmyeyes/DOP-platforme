package ma.ensa.dop.notification.amqp;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;

/** S68 - Annonce "compte.reinitialisation.demandee" (auth-service) : lien à envoyer par courriel, jamais journalisé. */
public record LienReinitialisation(
    @NotBlank @Email String email,
    @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{32,100}") String jeton,
    @NotNull Instant expireLe) {

    @Override
    public String toString() { return "LienReinitialisation[***]"; }
}
