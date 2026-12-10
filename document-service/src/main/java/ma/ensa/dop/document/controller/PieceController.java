package ma.ensa.dop.document.controller;

import jakarta.servlet.http.HttpServletRequest;
import ma.ensa.dop.commons.journal.ResolveurIpClient;
import ma.ensa.dop.document.dto.PieceResponse;
import ma.ensa.dop.document.service.PieceService;
import ma.ensa.dop.document.service.PieceService.Appelant;
import ma.ensa.dop.document.service.PieceService.FichierDechiffre;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/** S22/S23 - Pièces justificatives d'une déclaration. Réservé au déclarant propriétaire. */
@RestController
@RequestMapping("/declarations/{declarationId}/pieces")
@PreAuthorize("hasRole('DECLARANT')")
public class PieceController {
    private final PieceService service;
    private final ResolveurIpClient ips;

    public PieceController(PieceService service, ResolveurIpClient ips) { this.service = service; this.ips = ips; }

    static Appelant appelant(ResolveurIpClient ips, JwtAuthenticationToken auth, HttpServletRequest requete) {
        return new Appelant(auth.getName(), auth.getToken().getTokenValue(), ips.resoudre(requete));
    }

    private Appelant appelant(JwtAuthenticationToken auth, HttpServletRequest requete) {
        return appelant(ips, auth, requete);
    }

    /** Un ou plusieurs fichiers dans le champ multipart "fichiers". */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public List<PieceResponse> deposer(@PathVariable long declarationId, @RequestParam("fichiers") List<MultipartFile> fichiers,
                                       JwtAuthenticationToken auth, HttpServletRequest requete) {
        return service.deposer(declarationId, fichiers, appelant(auth, requete));
    }

    @GetMapping
    public List<PieceResponse> lister(@PathVariable long declarationId, JwtAuthenticationToken auth, HttpServletRequest requete) {
        return service.lister(declarationId, appelant(auth, requete));
    }

    @GetMapping("/{pieceId}")
    public ResponseEntity<byte[]> telecharger(@PathVariable long declarationId, @PathVariable String pieceId,
                                              JwtAuthenticationToken auth, HttpServletRequest requete) {
        return servir(service.telecharger(declarationId, pieceId, appelant(auth, requete)));
    }

    /** Fichier déchiffré servi en pièce jointe, jamais mis en cache. */
    static ResponseEntity<byte[]> servir(FichierDechiffre f) {
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(f.typeMime()))
            .header("Content-Disposition", enTeteTelechargement(f.nomFichier()))
            .cacheControl(CacheControl.noStore())                        // pas de copie en cache d'un document personnel
            .body(f.contenu());
    }

    /** RFC 6266 : nom ASCII simple, ou repli ASCII + nom UTF-8 encodé (filename*) pour les accents. */
    static String enTeteTelechargement(String nom) {
        boolean ascii = nom.chars().allMatch(c -> c >= 0x20 && c < 0x7F);
        if (ascii) return ContentDisposition.attachment().filename(nom).build().toString();
        String repli = nom.replaceAll("[^\\x20-\\x7E]", "_");
        return ContentDisposition.attachment().filename(repli).build() + "; filename*=UTF-8''"
            + java.net.URLEncoder.encode(nom, StandardCharsets.UTF_8).replace("+", "%20");
    }

    @DeleteMapping("/{pieceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimer(@PathVariable long declarationId, @PathVariable String pieceId,
                          JwtAuthenticationToken auth, HttpServletRequest requete) {
        service.supprimer(declarationId, pieceId, appelant(auth, requete));
    }
}
