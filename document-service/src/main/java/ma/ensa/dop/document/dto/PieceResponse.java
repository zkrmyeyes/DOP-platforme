package ma.ensa.dop.document.dto;

import java.time.Instant;

/** Métadonnées d'une pièce (le contenu se télécharge à part). */
public record PieceResponse(String id, String nomFichier, String typeMime, long taille, String empreinteSha256,
                            Instant deposeeLe) {}
