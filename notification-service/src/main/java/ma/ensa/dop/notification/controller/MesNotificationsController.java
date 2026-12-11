package ma.ensa.dop.notification.controller;

import ma.ensa.dop.notification.dto.NotificationResponse;
import ma.ensa.dop.notification.service.Destinataire;
import ma.ensa.dop.notification.service.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * S49 - Centre de notifications : chaque utilisateur connecté lit et marque comme lues SES notifications,
 * identifié par le JWT (claim "sub"), jamais par un paramètre de la requête.
 */
@RestController
@RequestMapping("/mes-notifications")
@PreAuthorize("isAuthenticated()")   // S54 : règle explicite ; le contrôle fin porte sur le destinataire (ABAC)
public class MesNotificationsController {
    private static final String RESSORT = "RESSORT_";
    private final NotificationService service;

    public MesNotificationsController(NotificationService service) { this.service = service; }

    @GetMapping
    public List<NotificationResponse> lister(@RequestParam(defaultValue = "50") int limite, Authentication auth) {
        return service.lister(destinataire(auth), limite);
    }

    @GetMapping("/non-lues")
    public Map<String, Long> nonLues(Authentication auth) {
        return Map.of("nombre", service.nonLues(destinataire(auth)));
    }

    @PostMapping("/{id}/lue")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void marquerLue(@PathVariable Long id, Authentication auth) {
        service.marquerLue(id, auth.getName());
    }

    @PostMapping("/lues")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void marquerToutesLues(Authentication auth) {
        service.marquerToutesLues(destinataire(auth));
    }

    /**
     * L'utilisateur tel que l'atteste son jeton ; son ressort seulement s'il est magistrat (claims "role" et "ressort",
     * convertis en ROLE_MAGISTRAT et RESSORT_xxx par JetonsDop) : il reçoit alors les notifications de son ressort (S32).
     */
    static Destinataire destinataire(Authentication auth) {
        Set<String> droits = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
        String ressort = !droits.contains("ROLE_MAGISTRAT") ? null : droits.stream()
            .filter(d -> d.startsWith(RESSORT)).map(d -> d.substring(RESSORT.length())).findFirst().orElse(null);
        return new Destinataire(auth.getName(), ressort);
    }

    @ExceptionHandler(NoSuchElementException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public Map<String, String> introuvable(NoSuchElementException e) {
        return Map.of("error", e.getMessage());
    }
}
