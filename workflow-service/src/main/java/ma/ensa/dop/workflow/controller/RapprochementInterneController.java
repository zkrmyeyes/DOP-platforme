package ma.ensa.dop.workflow.controller;

import jakarta.validation.Valid;
import ma.ensa.dop.workflow.dto.RapprochementEnregistre;
import ma.ensa.dop.workflow.dto.RapprochementRecu;
import ma.ensa.dop.workflow.service.RapprochementService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * S31 - Point d'entrée interne (compte de service, HTTP Basic, voir AppelsInternesAutoConfiguration de dop-commons) :
 * reconciliation-service y dépose le résultat du rapprochement d'une déclaration. Non routé par la gateway ; chaque
 * appel est journalisé (S67, action RAPPROCHEMENT).
 */
@RestController
@RequestMapping("/interne/rapprochements")
@PreAuthorize("hasRole('SERVICE')")
public class RapprochementInterneController {
    private final RapprochementService service;

    public RapprochementInterneController(RapprochementService service) { this.service = service; }

    /** 201 : rapprochement enregistré ; 200 : il l'était déjà (envoi rejoué), rien n'est modifié. */
    @PostMapping
    public ResponseEntity<RapprochementEnregistre> enregistrer(@Valid @RequestBody RapprochementRecu recu) {
        RapprochementEnregistre r = service.enregistrer(recu);
        return ResponseEntity.status(r.dejaRecu() ? HttpStatus.OK : HttpStatus.CREATED).body(r);
    }
}
