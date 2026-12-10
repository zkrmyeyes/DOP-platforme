package ma.ensa.dop.declaration.controller;

import jakarta.validation.Valid;
import ma.ensa.dop.declaration.dto.BeneficiaireRequest;
import ma.ensa.dop.declaration.dto.BeneficiaireResponse;
import ma.ensa.dop.declaration.service.BeneficiaireService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** S18 - Conjoint et enfants mineurs d'une déclaration. Réservé aux agents déclarants. */
@RestController
@RequestMapping("/declarations/{declarationId}/beneficiaires")
@PreAuthorize("hasRole('DECLARANT')")
public class BeneficiaireController {
    private final BeneficiaireService service;

    public BeneficiaireController(BeneficiaireService service) { this.service = service; }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BeneficiaireResponse ajouter(@PathVariable Long declarationId,
                                        @Valid @RequestBody BeneficiaireRequest req, Authentication auth) {
        return service.ajouter(auth.getName(), declarationId, req);
    }

    @GetMapping
    public List<BeneficiaireResponse> lister(@PathVariable Long declarationId, Authentication auth) {
        return service.lister(auth.getName(), declarationId);
    }

    @PutMapping("/{beneficiaireId}")
    public BeneficiaireResponse modifier(@PathVariable Long declarationId, @PathVariable Long beneficiaireId,
                                         @Valid @RequestBody BeneficiaireRequest req, Authentication auth) {
        return service.modifier(auth.getName(), declarationId, beneficiaireId, req);
    }

    @DeleteMapping("/{beneficiaireId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable Long declarationId, @PathVariable Long beneficiaireId, Authentication auth) {
        service.supprimer(auth.getName(), declarationId, beneficiaireId);
    }
}
