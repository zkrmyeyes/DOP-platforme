package ma.ensa.dop.document.controller;

import ma.ensa.dop.document.exception.DeclarationIntrouvableException;
import ma.ensa.dop.document.exception.DeclarationNonDeposeeException;
import ma.ensa.dop.document.exception.DeclarationVerrouilleeException;
import ma.ensa.dop.document.exception.FichierAltereException;
import ma.ensa.dop.document.exception.FichierRefuseException;
import ma.ensa.dop.document.exception.PieceIntrouvableException;
import ma.ensa.dop.document.exception.RessortManquantException;
import ma.ensa.dop.document.exception.ServiceIndisponibleException;
import ma.ensa.dop.document.service.PieceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.LinkedHashMap;
import java.util.Map;

/** Erreurs renvoyées au format {"error": "..."} comme les autres services. */
@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private final DataSize tailleMax;

    public ApiExceptionHandler(@Value("${dop.document.taille-max:5MB}") DataSize tailleMax) { this.tailleMax = tailleMax; }

    private static ResponseEntity<Map<String, Object>> erreur(HttpStatus statut, String message) {
        return ResponseEntity.status(statut).body(Map.of("error", message));
    }

    @ExceptionHandler({DeclarationIntrouvableException.class, PieceIntrouvableException.class})
    ResponseEntity<Map<String, Object>> introuvable(RuntimeException e) { return erreur(HttpStatus.NOT_FOUND, e.getMessage()); }

    @ExceptionHandler({DeclarationVerrouilleeException.class, DeclarationNonDeposeeException.class})
    ResponseEntity<Map<String, Object>> conflit(RuntimeException e) { return erreur(HttpStatus.CONFLICT, e.getMessage()); }

    @ExceptionHandler(FichierRefuseException.class)
    ResponseEntity<Map<String, Object>> refuse(FichierRefuseException e) {
        Map<String, Object> corps = new LinkedHashMap<>();
        corps.put("error", e.getMessage());
        if (e.getFichier() != null) corps.put("fichier", e.getFichier());
        return ResponseEntity.status(e.getStatut()).body(corps);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, Object>> tropGros(MaxUploadSizeExceededException e) {
        return erreur(HttpStatus.PAYLOAD_TOO_LARGE, "fichier trop volumineux : " + PieceService.lisible(tailleMax) + " maximum");
    }

    @ExceptionHandler({MissingServletRequestPartException.class, MissingServletRequestParameterException.class})
    ResponseEntity<Map<String, Object>> sansFichier(Exception e) {
        return erreur(HttpStatus.BAD_REQUEST, "aucun fichier reçu (champ \"fichiers\")");
    }

    @ExceptionHandler(FichierAltereException.class)
    ResponseEntity<Map<String, Object>> altere(FichierAltereException e) {
        log.error("ALERTE INTÉGRITÉ : document chiffré illisible (altération ou mauvaise clé)", e);
        return erreur(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage());
    }

    /** S54 - Magistrat sans ressort affecté : aucune pièce en examen ne lui est accessible. */
    @ExceptionHandler(RessortManquantException.class)
    ResponseEntity<Map<String, Object>> sansRessort(RessortManquantException e) { return erreur(HttpStatus.FORBIDDEN, e.getMessage()); }

    @ExceptionHandler(ServiceIndisponibleException.class)
    ResponseEntity<Map<String, Object>> indisponible(ServiceIndisponibleException e) {
        return erreur(HttpStatus.SERVICE_UNAVAILABLE, "Service momentanément indisponible, réessayez dans quelques instants");
    }
}
