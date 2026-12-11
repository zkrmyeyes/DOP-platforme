package ma.ensa.dop.workflow.dto;

/**
 * S31 - Réponse à reconciliation-service : le rapprochement est enregistré ({@code dejaRecu} : il l'était déjà, le
 * nouvel envoi est sans effet). {@code dossierId} est null tant que le dossier de suivi n'est pas ouvert.
 */
public record RapprochementEnregistre(Long id, Long declarationId, int nombreEcarts, boolean dejaRecu, Long dossierId) {}
