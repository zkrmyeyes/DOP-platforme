package ma.ensa.dop.declaration.controller;

import ma.ensa.dop.declaration.dto.DeclarationExamenResponse;
import ma.ensa.dop.declaration.service.ExamenService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * S26 - Vue détaillée d'une déclaration déposée pour le magistrat de son ressort (claim "ressort" du JWT).
 * Le dossier de suivi correspondant (statut "En examen"...) est tenu par workflow-service.
 */
@RestController
@RequestMapping("/declarations/examen")
@PreAuthorize("hasRole('MAGISTRAT')")
public class ExamenController {
    private final ExamenService examen;

    public ExamenController(ExamenService examen) { this.examen = examen; }

    @GetMapping("/{id}")
    public DeclarationExamenResponse consulter(@PathVariable Long id, JwtAuthenticationToken auth) {
        return examen.consulter(id, auth.getToken().getClaimAsString("ressort"));
    }
}
