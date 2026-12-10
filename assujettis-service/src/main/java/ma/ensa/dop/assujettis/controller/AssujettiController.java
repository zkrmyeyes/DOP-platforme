package ma.ensa.dop.assujettis.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import ma.ensa.dop.assujettis.dto.AssujettiRequest;
import ma.ensa.dop.assujettis.dto.AssujettiResponse;
import ma.ensa.dop.assujettis.dto.ConformiteResponse;
import ma.ensa.dop.assujettis.dto.CategorieRequest;
import ma.ensa.dop.assujettis.dto.ImportResultResponse;
import ma.ensa.dop.assujettis.dto.TableauDeBordResponse;
import ma.ensa.dop.assujettis.entity.Categorie;
import ma.ensa.dop.assujettis.entity.Ressort;
import ma.ensa.dop.assujettis.exception.RessortManquantException;
import ma.ensa.dop.assujettis.service.AssujettiService;
import ma.ensa.dop.assujettis.service.TableauDeBordService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** S11 (import + liste), S13 (échéances), S69 (catégories) et S70 (validation de la liste). */
@RestController
@RequestMapping("/assujettis")
@Validated
public class AssujettiController {
    private final AssujettiService service;
    private final TableauDeBordService tableau;

    public AssujettiController(AssujettiService service, TableauDeBordService tableau) {
        this.service = service;
        this.tableau = tableau;
    }

    /**
     * S74 - Tableau de bord de conformité (nombres seulement). Autorité de tutelle : toute la liste ; magistrat :
     * sa juridiction (ABAC), lue dans son jeton ; un magistrat sans ressort est refusé avec une explication (403).
     */
    @GetMapping("/tableau-de-bord")
    @PreAuthorize("hasAnyRole('AUTORITE_TUTELLE','MAGISTRAT')")
    public TableauDeBordResponse tableauDeBord(Authentication auth) {
        List<String> droits = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
        if (droits.contains("ROLE_AUTORITE_TUTELLE")) return tableau.calculer(null);
        return tableau.calculer(TableauDeBordService.ressortDe(droits).orElseThrow(RessortManquantException::new));
    }

    // ----- S11 : import CSV -----
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('AUTORITE_TUTELLE')")
    public ImportResultResponse importerCsv(@RequestParam("file") MultipartFile file, Authentication auth) {
        return service.importerCsv(file, auth.getName());
    }

    // ----- S11 : saisie via formulaire (un assujetti à la fois) -----
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('AUTORITE_TUTELLE')")
    public ImportResultResponse ajouter(@Valid @RequestBody AssujettiRequest req, Authentication auth) {
        return service.ajouterParFormulaire(req, auth.getName());
    }

    // ----- S11 : liste visible et horodatée ; S69 : filtre par catégorie (?categorie=...) -----
    @GetMapping
    @PreAuthorize("hasRole('AUTORITE_TUTELLE')")   // S65 : l'administrateur n'a aucun accès au contenu métier
    public List<AssujettiResponse> lister(@RequestParam(required = false) Categorie categorie) {
        return service.lister(categorie);
    }

    // ----- S47 : indicateur de conformité (déclarations déposées / en attente / en retard) -----
    @GetMapping("/conformite")
    @PreAuthorize("hasRole('AUTORITE_TUTELLE')")
    public ConformiteResponse conformite() { return service.conformite(); }

    // ----- S69 : catégorie modifiable (changement tracé) -----
    @PatchMapping("/{id}/categorie")
    @PreAuthorize("hasRole('AUTORITE_TUTELLE')")
    public AssujettiResponse changerCategorie(@PathVariable Long id, @Valid @RequestBody CategorieRequest req,
                                              Authentication auth) {
        return service.changerCategorie(id, req.categorie(), auth.getName());
    }

    @GetMapping("/imports")
    @PreAuthorize("hasRole('AUTORITE_TUTELLE')")   // S65 : l'administrateur n'a aucun accès au contenu métier
    public List<ImportResultResponse> historique() { return service.historiqueImports(); }

    // ----- S70 : validation d'une liste importée (date et auteur conservés) -----
    @PostMapping("/imports/{id}/validation")
    @PreAuthorize("hasRole('AUTORITE_TUTELLE')")
    public ImportResultResponse valider(@PathVariable Long id, Authentication auth) {
        return service.valider(id, auth.getName());
    }

    /** S69 - Catégories et juridictions acceptées (listes déroulantes du frontend, modèle de fichier CSV). */
    @GetMapping("/referentiels")
    @PreAuthorize("hasRole('AUTORITE_TUTELLE')")
    public Map<String, Object> referentiels() {
        return Map.of(
            "categories", Arrays.stream(Categorie.values())
                .map(c -> Map.of("code", c.name(), "libelle", c.libelle())).toList(),
            "ressorts", Arrays.stream(Ressort.values())
                .map(r -> Map.of("code", r.name(), "libelle", r.libelle())).toList());
    }

    // ----- S13 : échéances à venir / dépassées (utile pour les notifications) -----
    @GetMapping("/echeances")
    @PreAuthorize("hasRole('AUTORITE_TUTELLE')")   // S65 : l'administrateur n'a aucun accès au contenu métier
    public List<AssujettiResponse> echeances(@RequestParam(defaultValue = "30") @Min(0) @Max(365) int jours) {
        return service.echeancesAvant(jours);
    }
}
