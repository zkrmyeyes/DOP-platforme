package ma.ensa.dop.workflow.controller;

import jakarta.validation.Valid;
import ma.ensa.dop.workflow.dto.ClotureRequest;
import ma.ensa.dop.workflow.dto.DossierResponse;
import ma.ensa.dop.workflow.dto.EtapeResponse;
import ma.ensa.dop.workflow.dto.ObservationRequest;
import ma.ensa.dop.workflow.dto.PageDossiers;
import ma.ensa.dop.workflow.dto.TransmissionRequest;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.StatutDossier;
import ma.ensa.dop.workflow.service.DossierService;
import ma.ensa.dop.workflow.service.Magistrat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

/**
 * Espace magistrat (S25, S26, S27, S30, S72) : dossiers de suivi de SON ressort uniquement (claim "ressort" du JWT).
 * Via la gateway : /workflow/dossiers/...
 */
@RestController
@RequestMapping("/dossiers")
@PreAuthorize("hasRole('MAGISTRAT')")
public class DossierController {
    private final DossierService service;

    public DossierController(DossierService service) { this.service = service; }

    /** Le magistrat tel que l'atteste son jeton (jamais la requête). */
    static Magistrat magistrat(JwtAuthenticationToken auth) {
        return new Magistrat(auth.getName().trim().toLowerCase(Locale.ROOT),
            Ressort.depuisCode(auth.getToken().getClaimAsString("ressort")));
    }

    /** S35 - {@code tri} : "depot" (le plus récent d'abord, par défaut) ou "risque" (score décroissant). */
    @GetMapping
    public PageDossiers lister(@RequestParam(required = false) StatutDossier statut,
                               @RequestParam(defaultValue = DossierService.TRI_DEPOT) String tri,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "20") int taille,
                               JwtAuthenticationToken auth) {
        return service.lister(magistrat(auth), statut, tri, page, taille);
    }

    @GetMapping("/{id}")
    public DossierResponse consulter(@PathVariable Long id, JwtAuthenticationToken auth) {
        return service.consulter(magistrat(auth), id);
    }

    @GetMapping("/{id}/historique")
    public List<EtapeResponse> historique(@PathVariable Long id, JwtAuthenticationToken auth) {
        return service.historique(magistrat(auth), id);
    }

    /** S26 - Ouvre l'examen : le dossier passe "En examen". */
    @PostMapping("/{id}/examen")
    public DossierResponse examiner(@PathVariable Long id, JwtAuthenticationToken auth) {
        return service.commencerExamen(magistrat(auth), id);
    }

    /** S27 - Observation : texte enregistré, délai de réponse de 60 jours déclenché, déclarant prévenu. */
    @PostMapping("/{id}/observations")
    public DossierResponse observer(@PathVariable Long id, @Valid @RequestBody ObservationRequest req,
                                    JwtAuthenticationToken auth) {
        return service.observer(magistrat(auth), id, req.texte());
    }

    /** S30 - Clôture : le dossier n'est plus modifiable ensuite. */
    @PostMapping("/{id}/cloture")
    public DossierResponse cloturer(@PathVariable Long id, @Valid @RequestBody ClotureRequest req,
                                    JwtAuthenticationToken auth) {
        return service.cloturer(magistrat(auth), id, req.motif());
    }

    /** S72 - Transmission au parquet d'un dossier mis en demeure resté sans régularisation (statut définitif). */
    @PostMapping("/{id}/transmission-parquet")
    public DossierResponse transmettre(@PathVariable Long id, @Valid @RequestBody TransmissionRequest req,
                                       JwtAuthenticationToken auth) {
        return service.transmettreAuParquet(magistrat(auth), id, req.motif());
    }
}
