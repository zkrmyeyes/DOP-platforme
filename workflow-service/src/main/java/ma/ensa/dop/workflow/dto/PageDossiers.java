package ma.ensa.dop.workflow.dto;

import java.util.List;

/** Une page de la liste des dossiers du ressort, du plus récent au plus ancien. */
public record PageDossiers(List<DossierResume> dossiers, int page, int taille, long total) {}
