package ma.ensa.dop.declaration.controller;

import jakarta.validation.Valid;
import ma.ensa.dop.declaration.dto.BienMobilierRequest;
import ma.ensa.dop.declaration.dto.BienMobilierResponse;
import ma.ensa.dop.declaration.dto.BiensMobiliersResponse;
import ma.ensa.dop.declaration.service.BienMobilierService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** S16 - Biens mobiliers d'une déclaration. Réservé aux agents déclarants. */
@RestController
@RequestMapping("/declarations/{declarationId}/biens-mobiliers")
@PreAuthorize("hasRole('DECLARANT')")
public class BienMobilierController {
    private final BienMobilierService service;

    public BienMobilierController(BienMobilierService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BienMobilierResponse ajouter(@PathVariable Long declarationId,
                                        @Valid @RequestBody BienMobilierRequest req, Authentication auth) {
        return service.ajouter(auth.getName(), declarationId, req);
    }

    @GetMapping
    public BiensMobiliersResponse lister(@PathVariable Long declarationId, Authentication auth) {
        return service.lister(auth.getName(), declarationId);
    }

    @PutMapping("/{bienId}")
    public BienMobilierResponse modifier(@PathVariable Long declarationId, @PathVariable Long bienId,
                                         @Valid @RequestBody BienMobilierRequest req, Authentication auth) {
        return service.modifier(auth.getName(), declarationId, bienId, req);
    }

    @DeleteMapping("/{bienId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable Long declarationId, @PathVariable Long bienId, Authentication auth) {
        service.supprimer(auth.getName(), declarationId, bienId);
    }
}
