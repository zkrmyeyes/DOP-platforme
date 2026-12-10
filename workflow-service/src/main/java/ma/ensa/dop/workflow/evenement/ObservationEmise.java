package ma.ensa.dop.workflow.evenement;

import java.time.Instant;
import java.time.LocalDate;

/**
 * S27 - Annonce "dossier.observation.emise" (table d'envoi, même transaction que l'observation) : le déclarant
 * doit être prévenu (S71) qu'il a {@code delaiJours} jours, jusqu'au {@code echeance}, pour répondre.
 * Aucun contenu : ni le texte de l'observation, ni le magistrat. Le déclarant lit l'observation dans son espace.
 */
public record ObservationEmise(Long dossierId, Long declarationId, String numeroDepot, String declarantEmail,
                               Long observationId, Instant emiseLe, int delaiJours, LocalDate echeance) {}
