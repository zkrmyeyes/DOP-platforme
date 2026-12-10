package ma.ensa.dop.commons.evenements;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Locale;

/**
 * S37 - Annonce "echeance.rappel" : une échéance du déclarant approche. Publiée par le service qui suit cette
 * échéance (tâche planifiée quotidienne, une seule fois par échéance), reçue par notification-service qui prévient
 * le déclarant (centre de notifications et courriel). Contrat partagé par les émetteurs et le consommateur.
 * Aucun contenu métier : la nature de l'échéance, sa date et des références.
 *
 * @param reference     clé métier de l'échéance (une seule notification par référence), ex. "observation:12"
 * @param nature        échéance concernée
 * @param destinataire  e-mail du déclarant (identifiant de son compte)
 * @param echeance      dernier jour du délai (heure du Maroc) : agir ce jour-là reste dans le délai
 * @param declarationId déclaration concernée quand elle existe (brouillon de cessation, déclaration déposée)
 * @param numeroDepot   numéro de dépôt quand la déclaration est déposée
 * @param emisLe        moment du rappel (sert à calculer les jours restants annoncés)
 */
public record RappelEcheance(
    @NotBlank @Size(max = 70) @Pattern(regexp = "[a-z0-9:-]+") String reference,
    @NotNull Nature nature,
    @NotBlank @Email @Size(max = 254) String destinataire,
    @NotNull LocalDate echeance,
    @Positive Long declarationId,
    @Pattern(regexp = "DOP-\\d{4}-\\d{6,}") String numeroDepot,
    @NotNull Instant emisLe) {

    /** Échéances rappelées au déclarant. */
    public enum Nature {
        /** S13 - Déclaration initiale après l'entrée en fonction (assujettis-service). */
        DECLARATION_INITIALE,
        /** S66 - Déclaration de cessation de fonctions dont le brouillon n'est pas encore déposé (declaration-service). */
        DECLARATION_CESSATION,
        /** S27 - Réponse à une observation d'un magistrat (workflow-service). */
        REPONSE_OBSERVATION,
        /** S29 - Régularisation après une mise en demeure (workflow-service). */
        REGULARISATION
    }

    public RappelEcheance {
        if (destinataire != null) destinataire = destinataire.trim().toLowerCase(Locale.ROOT);
    }

    /** Déclaration initiale d'un assujetti : la référence change avec l'échéance (fiche réimportée, autre date). */
    public static RappelEcheance declarationInitiale(long assujettiId, String email, LocalDate echeance, Instant le) {
        return new RappelEcheance("declaration-initiale:" + assujettiId + ":" + echeance, Nature.DECLARATION_INITIALE,
            email, echeance, null, null, le);
    }

    /** Déclaration de cessation encore en brouillon : la référence change si la date de cessation est corrigée. */
    public static RappelEcheance cessation(long declarationId, String email, LocalDate echeance, Instant le) {
        return new RappelEcheance("cessation:" + declarationId + ":" + echeance, Nature.DECLARATION_CESSATION,
            email, echeance, declarationId, null, le);
    }

    /** Observation sans réponse : son échéance ne change jamais. */
    public static RappelEcheance reponseObservation(long observationId, long declarationId, String numeroDepot,
                                                    String email, LocalDate echeance, Instant le) {
        return new RappelEcheance("observation:" + observationId, Nature.REPONSE_OBSERVATION, email, echeance,
            declarationId, numeroDepot, le);
    }

    /** Mise en demeure non régularisée : son échéance ne change jamais. */
    public static RappelEcheance regularisation(long observationId, long declarationId, String numeroDepot,
                                                String email, LocalDate echeance, Instant le) {
        return new RappelEcheance("regularisation:" + observationId, Nature.REGULARISATION, email, echeance,
            declarationId, numeroDepot, le);
    }
}
