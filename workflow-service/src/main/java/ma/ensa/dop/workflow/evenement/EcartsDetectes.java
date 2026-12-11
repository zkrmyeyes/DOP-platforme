package ma.ensa.dop.workflow.evenement;

import ma.ensa.dop.workflow.entity.Ressort;

import java.time.Instant;

/**
 * S32 - Annonce "rapprochement.ecarts-detectes" (table d'envoi, même transaction que le rattachement au dossier) : le
 * rapprochement du dépôt {@code numeroDepot} a trouvé {@code nombreEcarts} écart(s) ; les magistrats du ressort
 * doivent en être prévenus (notification-service). Aucun contenu : ni les biens, ni les revenus, ni l'agent.
 */
public record EcartsDetectes(Long dossierId, Long declarationId, String numeroDepot, Ressort ressort, int nombreEcarts,
                             Instant detectesLe) {}
