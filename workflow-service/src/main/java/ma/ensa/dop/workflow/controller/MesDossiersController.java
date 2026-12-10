package ma.ensa.dop.workflow.controller;

import jakarta.validation.Valid;
import ma.ensa.dop.workflow.dto.MonDossierResponse;
import ma.ensa.dop.workflow.dto.ReponseRequest;
import ma.ensa.dop.workflow.service.EspaceDeclarantService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

/**
 * S28 - Espace du déclarant (via la gateway : /workflow/mes-dossiers/...) : suivi du contrôle de ses
 * déclarations et réponses aux observations. L'e-mail vient du JWT, jamais de la requête.
 */
@RestController
@RequestMapping("/mes-dossiers")
@PreAuthorize("hasRole('DECLARANT')")
public class MesDossiersController {
    private final EspaceDeclarantService service;

    public MesDossiersController(EspaceDeclarantService service) { this.service = service; }

    private static String email(Authentication auth) { return auth.getName().trim().toLowerCase(Locale.ROOT); }

    @GetMapping
    public List<MonDossierResponse> mesDossiers(Authentication auth) {
        return service.mesDossiers(email(auth));
    }

    @GetMapping("/{id}")
    public MonDossierResponse monDossier(@PathVariable Long id, Authentication auth) {
        return service.monDossier(email(auth), id);
    }

    /** S28 - Réponse horodatée à une observation ; hors délai si reçue après l'échéance. */
    @PostMapping("/{id}/observations/{observationId}/reponse")
    public MonDossierResponse repondre(@PathVariable Long id, @PathVariable Long observationId,
                                       @Valid @RequestBody ReponseRequest req, Authentication auth) {
        return service.repondre(email(auth), id, observationId, req.texte());
    }
}
