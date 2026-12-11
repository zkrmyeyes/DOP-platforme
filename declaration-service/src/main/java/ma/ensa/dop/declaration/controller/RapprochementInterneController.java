package ma.ensa.dop.declaration.controller;

import ma.ensa.dop.declaration.dto.ContenuRapprochement;
import ma.ensa.dop.declaration.service.RapprochementInterneService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * S31 - Point d'entrée interne (compte de service de reconciliation-service, HTTP Basic, voir
 * AppelsInternesAutoConfiguration de dop-commons) : biens et revenus d'une déclaration déposée, à recouper avec les
 * administrations. Non routé par la gateway ; chaque lecture est journalisée (S67).
 */
@RestController
@RequestMapping("/interne/declarations")
@PreAuthorize("hasRole('SERVICE')")
public class RapprochementInterneController {
    private final RapprochementInterneService service;

    public RapprochementInterneController(RapprochementInterneService service) { this.service = service; }

    @GetMapping("/{id}/rapprochement")
    public ContenuRapprochement contenu(@PathVariable Long id) {
        return service.contenu(id);
    }
}
