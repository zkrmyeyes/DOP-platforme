package ma.ensa.dop.workflow.controller;

import jakarta.validation.Valid;
import ma.ensa.dop.workflow.dto.DecisionEcartRequest;
import ma.ensa.dop.workflow.dto.RapprochementResponse;
import ma.ensa.dop.workflow.service.RapprochementService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Espace magistrat (S32, S33) : rapprochement d'un dossier de SON ressort avec les administrations, et qualification
 * des écarts. Via la gateway : /workflow/dossiers/{id}/rapprochement et /workflow/dossiers/{id}/ecarts/...
 */
@RestController
@RequestMapping("/dossiers/{id}")
@PreAuthorize("hasRole('MAGISTRAT')")
public class RapprochementController {
    private final RapprochementService service;

    public RapprochementController(RapprochementService service) { this.service = service; }

    /** S32 - Sources interrogées, écarts et leur détail, décisions prises ("effectue": false tant qu'il est en cours). */
    @GetMapping("/rapprochement")
    public RapprochementResponse consulter(@PathVariable Long id, JwtAuthenticationToken auth) {
        return service.consulter(DossierController.magistrat(auth), id);
    }

    /** S33 - Faux positif ou confirmé, avec le motif ; renvoie le rapprochement à jour. */
    @PostMapping("/ecarts/{ecartId}/decision")
    public RapprochementResponse qualifier(@PathVariable Long id, @PathVariable Long ecartId,
                                           @Valid @RequestBody DecisionEcartRequest req, JwtAuthenticationToken auth) {
        return service.qualifier(DossierController.magistrat(auth), id, ecartId, req.decision(), req.motif());
    }
}
