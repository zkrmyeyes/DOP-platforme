package ma.ensa.dop.auth.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import ma.ensa.dop.auth.dto.CreationCompteRequest;
import ma.ensa.dop.auth.dto.CreationCompteResponse;
import ma.ensa.dop.auth.dto.StatutCompteRequest;
import ma.ensa.dop.auth.dto.UpdateRessortRequest;
import ma.ensa.dop.auth.dto.UpdateRoleRequest;
import ma.ensa.dop.auth.dto.UserResponse;
import ma.ensa.dop.auth.service.UserAdminService;
import ma.ensa.dop.commons.journal.JournalAccesFilter;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * S48/S68 - Administration des comptes (rôle ADMIN). Chaque appel est tracé dans le journal d'audit
 * (dop.journal.chemins) : action, compte visé (identifiant), nouvelle valeur, auteur, IP, résultat.
 */
@RestController
@RequestMapping("/auth/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminController {
    private final UserAdminService service;

    public UserAdminController(UserAdminService service) { this.service = service; }

    @GetMapping
    public List<UserResponse> list() { return service.listUsers(); }

    /** S48 - Création d'un compte : le mot de passe provisoire n'est renvoyé qu'ici, une seule fois. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreationCompteResponse creer(@Valid @RequestBody CreationCompteRequest req, HttpServletRequest http) {
        CreationCompteResponse cree = service.creer(req);
        details(http, "compte " + cree.utilisateur().id() + ", role=" + req.role()
            + (req.ressort() != null ? ", ressort=" + req.ressort() : ""));
        return cree;
    }

    /** S48/S68 - Désactivation (connexion refusée) ou réactivation d'un compte (jamais le sien). */
    @PutMapping("/{id}/statut")
    public UserResponse changerStatut(@PathVariable Long id, @Valid @RequestBody StatutCompteRequest req,
                                      Authentication auth, HttpServletRequest http) {
        details(http, "compte " + id + ", actif=" + req.actif());
        return service.changerStatut(id, req.actif(), auth.getName());
    }

    @PutMapping("/{id}/role")
    public UserResponse assignRole(@PathVariable Long id, @Valid @RequestBody UpdateRoleRequest req,
                                   Authentication auth, HttpServletRequest http) {
        details(http, "compte " + id + ", role=" + req.role());
        return service.assignRole(id, req.role(), auth.getName());
    }

    /** S68 - Nouveau mot de passe provisoire (montré une fois, durée limitée) ; jamais pour son propre compte. */
    @PutMapping("/{id}/mot-de-passe")
    public CreationCompteResponse reinitialiserMotDePasse(@PathVariable Long id, Authentication auth,
                                                          HttpServletRequest http) {
        details(http, "compte " + id);
        return service.reinitialiserMotDePasse(id, auth.getName());
    }

    /** S64 - Appareil d'authentification perdu : l'utilisateur devra se réenrôler (MFA obligatoire) ou s'en passer. */
    @DeleteMapping("/{id}/mfa")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetMfa(@PathVariable Long id, Authentication auth, HttpServletRequest http) {
        details(http, "compte " + id);
        service.reinitialiserMfa(id, auth.getName());
    }

    @PutMapping("/{id}/ressort")
    public UserResponse assignRessort(@PathVariable Long id, @Valid @RequestBody UpdateRessortRequest req,
                                      HttpServletRequest http) {
        details(http, "compte " + id + ", ressort=" + req.ressort());
        return service.assignRessort(id, req.ressort());
    }

    /** Complément de l'entrée de journal : identifiant du compte et valeur demandée, jamais d'adresse ni de secret. */
    private static void details(HttpServletRequest http, String texte) {
        http.setAttribute(JournalAccesFilter.ATTRIBUT_DETAILS, texte);
    }
}
