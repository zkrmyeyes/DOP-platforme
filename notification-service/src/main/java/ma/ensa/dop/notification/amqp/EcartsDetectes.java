package ma.ensa.dop.notification.amqp;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.time.Instant;

/**
 * S32 - Annonce "rapprochement.ecarts-detectes" (workflow-service) : le rapprochement d'une déclaration avec les
 * administrations a trouvé des écarts ; les magistrats du ressort doivent les examiner. Dossier, dépôt, ressort et
 * nombre d'écarts seulement : jamais leur contenu, ni l'agent.
 */
public record EcartsDetectes(
    @NotNull @Positive Long dossierId,
    @NotNull @Positive Long declarationId,
    @NotBlank @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") String numeroDepot,
    @NotBlank @Pattern(regexp = "[A-Z_]{1,30}") String ressort,
    @Positive int nombreEcarts,
    @NotNull Instant detectesLe) {}
