package ma.ensa.dop.declaration.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import ma.ensa.dop.commons.journal.ResolveurIpClient;
import ma.ensa.dop.declaration.dto.CreateDeclarationRequest;
import ma.ensa.dop.declaration.dto.DeclarationResponse;
import ma.ensa.dop.declaration.dto.HistoriqueEntree;
import ma.ensa.dop.declaration.dto.UpdateBrouillonRequest;
import ma.ensa.dop.declaration.dto.SoumissionRequest;
import ma.ensa.dop.declaration.exception.ChampInvalideException;
import ma.ensa.dop.declaration.service.DeclarationService;
import ma.ensa.dop.declaration.service.SoumissionService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** S14 - Brouillons de déclaration. Réservé aux agents déclarants. */
@RestController
@RequestMapping("/declarations")
@PreAuthorize("hasRole('DECLARANT')")
public class DeclarationController {
    private final DeclarationService service;
    private final SoumissionService soumission;
    private final ResolveurIpClient ips;

    public DeclarationController(DeclarationService service, SoumissionService soumission, ResolveurIpClient ips) {
        this.service = service; this.soumission = soumission; this.ips = ips;
    }

    // auth.getName() = "sub" du JWT = e-mail du compte (voir JwtService dans auth-service)

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DeclarationResponse creer(@Valid @RequestBody CreateDeclarationRequest req, Authentication auth) {
        return service.creer(auth.getName(), req);
    }

    @GetMapping
    public List<DeclarationResponse> mesDeclarations(Authentication auth) {
        return service.lister(auth.getName());
    }

    /** S21 - Historique : ?ordre=desc (défaut, la plus récente d'abord) ou ?ordre=asc. */
    @GetMapping("/historique")
    public List<HistoriqueEntree> historique(@RequestParam(defaultValue = "desc") String ordre, Authentication auth) {
        if (!ordre.equalsIgnoreCase("asc") && !ordre.equalsIgnoreCase("desc")) {
            throw new ChampInvalideException("ordre", "valeurs acceptées : asc ou desc");
        }
        return service.historique(auth.getName(), ordre.equalsIgnoreCase("asc"));
    }

    @GetMapping("/{id}")
    public DeclarationResponse reprendre(@PathVariable Long id, Authentication auth) {
        return service.obtenir(auth.getName(), id);
    }

    @PatchMapping("/{id}/brouillon")
    public DeclarationResponse sauvegarderBrouillon(@PathVariable Long id,
                                                    @Valid @RequestBody UpdateBrouillonRequest req,
                                                    Authentication auth) {
        return service.sauvegarder(auth.getName(), id, req);
    }

    /** S19 - Dépôt officiel : vérifie la complétude, passe au statut SOUMISE et attribue un numéro de dépôt. */
    @PostMapping("/{id}/soumission")
    public DeclarationResponse soumettre(@PathVariable Long id, @Valid @RequestBody SoumissionRequest req,
                                         JwtAuthenticationToken auth, HttpServletRequest requete) {
        return soumission.soumettre(auth.getName(), id, req, auth.getToken().getTokenValue(), ips.resoudre(requete));
    }
}
