package ma.ensa.dop.document.controller;

import jakarta.servlet.http.HttpServletRequest;
import ma.ensa.dop.commons.journal.ResolveurIpClient;
import ma.ensa.dop.document.service.PieceService.Appelant;
import ma.ensa.dop.document.service.RecepisseService;
import ma.ensa.dop.document.service.RecepisseService.RecepisseDechiffre;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** S24 - Téléchargement du récépissé signé par l'agent qui a déposé la déclaration. */
@RestController
@PreAuthorize("hasRole('DECLARANT')")
public class RecepisseController {
    private final RecepisseService service;
    private final ResolveurIpClient ips;

    public RecepisseController(RecepisseService service, ResolveurIpClient ips) { this.service = service; this.ips = ips; }

    @GetMapping("/declarations/{declarationId}/recepisse")
    public ResponseEntity<byte[]> telecharger(@PathVariable long declarationId, JwtAuthenticationToken auth,
                                              HttpServletRequest requete) {
        RecepisseDechiffre r = service.telecharger(declarationId,
            new Appelant(auth.getName(), auth.getToken().getTokenValue(), ips.resoudre(requete)));
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_PDF)
            .header("Content-Disposition", PieceController.enTeteTelechargement(r.nomFichier()))
            .header("X-Recepisse-Numero", r.numero())
            .cacheControl(CacheControl.noStore())
            .body(r.contenu());
    }
}
