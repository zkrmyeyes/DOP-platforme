package ma.ensa.dop.declaration.controller;

import jakarta.validation.Valid;
import ma.ensa.dop.declaration.dto.RevenuRequest;
import ma.ensa.dop.declaration.dto.RevenuResponse;
import ma.ensa.dop.declaration.dto.RevenusResponse;
import ma.ensa.dop.declaration.service.RevenuService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** S17 - Revenus de l'année précédente d'une déclaration. Réservé aux agents déclarants. */
@RestController
@RequestMapping("/declarations/{declarationId}/revenus")
@PreAuthorize("hasRole('DECLARANT')")
public class RevenuController {
    private final RevenuService service;

    public RevenuController(RevenuService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RevenuResponse ajouter(@PathVariable Long declarationId,
                                  @Valid @RequestBody RevenuRequest req, Authentication auth) {
        return service.ajouter(auth.getName(), declarationId, req);
    }

    @GetMapping
    public RevenusResponse lister(@PathVariable Long declarationId, Authentication auth) {
        return service.lister(auth.getName(), declarationId);
    }

    @PutMapping("/{revenuId}")
    public RevenuResponse modifier(@PathVariable Long declarationId, @PathVariable Long revenuId,
                                   @Valid @RequestBody RevenuRequest req, Authentication auth) {
        return service.modifier(auth.getName(), declarationId, revenuId, req);
    }

    @DeleteMapping("/{revenuId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable Long declarationId, @PathVariable Long revenuId, Authentication auth) {
        service.supprimer(auth.getName(), declarationId, revenuId);
    }
}
