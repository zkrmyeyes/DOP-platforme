package ma.ensa.dop.workflow.evenement;

import java.time.Instant;
import java.time.LocalDate;

/**
 * S29 - Annonce "dossier.mise-en-demeure" (table d'envoi, même transaction que la mise en demeure) : l'observation
 * {@code observationId} est restée sans réponse à son échéance ({@code echeanceObservation}) ; le déclarant doit
 * être prévenu (S71) qu'il peut encore régulariser jusqu'au {@code echeanceRegularisation}, faute de quoi le
 * dossier peut être transmis au parquet (S72). Aucun contenu : ni le texte de l'observation, ni le magistrat.
 */
public record MiseEnDemeure(Long dossierId, Long declarationId, String numeroDepot, String declarantEmail,
                            Long observationId, LocalDate echeanceObservation, Instant miseEnDemeureLe,
                            LocalDate echeanceRegularisation) {}
