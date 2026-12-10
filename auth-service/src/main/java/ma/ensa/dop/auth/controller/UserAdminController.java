package ma.ensa.dop.auth.controller;

import jakarta.validation.Valid;
import ma.ensa.dop.auth.dto.UpdateRessortRequest;
import ma.ensa.dop.auth.dto.UpdateRoleRequest;
import ma.ensa.dop.auth.dto.UserResponse;
import ma.ensa.dop.auth.service.UserAdminService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/auth/users")
@PreAuthorize("hasRole('ADMIN')")
public class UserAdminController {
    private final UserAdminService service;

    public UserAdminController(UserAdminService service) { this.service = service; }

    @GetMapping
    public List<UserResponse> list() { return service.listUsers(); }

    @PutMapping("/{id}/role")
    public UserResponse assignRole(@PathVariable Long id,
                                   @Valid @RequestBody UpdateRoleRequest req,
                                   Authentication auth) {
        return service.assignRole(id, req.role(), auth.getName());
    }

    /** S64 - Appareil d'authentification perdu : l'utilisateur devra se réenrôler (MFA obligatoire) ou s'en passer. */
    @DeleteMapping("/{id}/mfa")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetMfa(@PathVariable Long id, Authentication auth) {
        service.reinitialiserMfa(id, auth.getName());
    }

    @PutMapping("/{id}/ressort")
    public UserResponse assignRessort(@PathVariable Long id, @Valid @RequestBody UpdateRessortRequest req) {
        return service.assignRessort(id, req.ressort());
    }
}
