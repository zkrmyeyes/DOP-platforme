package ma.ensa.dop.assujettis.controller;

import jakarta.validation.Valid;
import ma.ensa.dop.assujettis.dto.DemandeIdentite;
import ma.ensa.dop.assujettis.dto.IdentiteAgent;
import ma.ensa.dop.assujettis.service.VerificationService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * S31 - Point d'entrée interne (compte de service, HTTP Basic, voir AppelsInternesAutoConfiguration de dop-commons) :
 * reconciliation-service y lit l'identité de l'agent qui vient de déposer, pour interroger les administrations.
 * Non routé par la gateway ; chaque appel est journalisé (S67).
 */
@RestController
@RequestMapping("/interne/assujettis")
@PreAuthorize("hasRole('SERVICE')")
public class IdentiteInterneController {
    private final VerificationService service;

    public IdentiteInterneController(VerificationService service) { this.service = service; }

    /** Identité de l'agent dont le compte a cette adresse ; 404 si elle ne figure sur aucune liste. */
    @PostMapping("/identite")
    public IdentiteAgent identite(@Valid @RequestBody DemandeIdentite demande) {
        return service.identite(demande.email());
    }
}
