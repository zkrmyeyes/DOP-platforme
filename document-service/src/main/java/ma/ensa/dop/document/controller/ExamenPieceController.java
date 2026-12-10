package ma.ensa.dop.document.controller;

import jakarta.servlet.http.HttpServletRequest;
import ma.ensa.dop.commons.journal.ResolveurIpClient;
import ma.ensa.dop.document.dto.PieceResponse;
import ma.ensa.dop.document.exception.RessortManquantException;
import ma.ensa.dop.document.service.PieceService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * S46 - Pièces justificatives d'une déclaration déposée, en lecture seule, pour le magistrat de son ressort.
 * declaration-service décide de l'accès (GET /declarations/examen/{id} avec le jeton du magistrat) ; une
 * déclaration hors ressort ou un brouillon répond 404 sans révéler son existence. Chaque accès est journalisé.
 */
@RestController
@RequestMapping("/examen/declarations/{declarationId}/pieces")
@PreAuthorize("hasRole('MAGISTRAT')")
public class ExamenPieceController {
    private final PieceService service;
    private final ResolveurIpClient ips;

    public ExamenPieceController(PieceService service, ResolveurIpClient ips) { this.service = service; this.ips = ips; }

    @GetMapping
    public List<PieceResponse> lister(@PathVariable long declarationId, JwtAuthenticationToken auth, HttpServletRequest requete) {
        exigerRessort(auth);
        return service.listerPourExamen(declarationId, PieceController.appelant(ips, auth, requete));
    }

    @GetMapping("/{pieceId}")
    public ResponseEntity<byte[]> telecharger(@PathVariable long declarationId, @PathVariable String pieceId,
                                              JwtAuthenticationToken auth, HttpServletRequest requete) {
        exigerRessort(auth);
        return PieceController.servir(service.telechargerPourExamen(declarationId, pieceId,
            PieceController.appelant(ips, auth, requete)));
    }

    /** S54 - Un magistrat sans ressort est refusé avec une explication (403), avant tout appel à declaration-service. */
    private static void exigerRessort(JwtAuthenticationToken auth) {
        String ressort = auth.getToken().getClaimAsString("ressort");
        if (ressort == null || ressort.isBlank()) throw new RessortManquantException();
    }
}
