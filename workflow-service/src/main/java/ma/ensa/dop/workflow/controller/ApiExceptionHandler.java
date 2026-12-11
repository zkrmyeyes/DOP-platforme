package ma.ensa.dop.workflow.controller;

import ma.ensa.dop.workflow.exception.DossierIntrouvableException;
import ma.ensa.dop.workflow.exception.EcartIntrouvableException;
import ma.ensa.dop.workflow.exception.ObservationIntrouvableException;
import ma.ensa.dop.workflow.exception.ParametreInvalideException;
import ma.ensa.dop.workflow.exception.RessortManquantException;
import ma.ensa.dop.workflow.exception.TransitionInterditeException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** Erreurs renvoyées au format {"error": "..."} comme les autres services. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static ResponseEntity<Map<String, Object>> erreur(HttpStatus statut, Map<String, Object> corps) {
        return ResponseEntity.status(statut).body(corps);
    }

    private static Map<String, Object> message(String texte) {
        Map<String, Object> corps = new LinkedHashMap<>();
        corps.put("error", texte);
        return corps;
    }

    @ExceptionHandler({DossierIntrouvableException.class, ObservationIntrouvableException.class,
        EcartIntrouvableException.class})
    ResponseEntity<Map<String, Object>> introuvable(RuntimeException e) {
        return erreur(HttpStatus.NOT_FOUND, message(e.getMessage()));
    }

    @ExceptionHandler(TransitionInterditeException.class)
    ResponseEntity<Map<String, Object>> transition(TransitionInterditeException e) {
        Map<String, Object> corps = message(e.getMessage());
        corps.put("statut", e.getStatut());
        return erreur(HttpStatus.CONFLICT, corps);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<Map<String, Object>> concurrence(ObjectOptimisticLockingFailureException e) {
        return erreur(HttpStatus.CONFLICT, message("Le dossier vient d'être modifié par ailleurs : le recharger puis recommencer"));
    }

    /** S31 : deux envois simultanés du même rapprochement ; le second, rejoué, recevra 200 (déjà reçu). */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Map<String, Object>> doublon(DataIntegrityViolationException e) {
        return erreur(HttpStatus.CONFLICT, message("Enregistrement concurrent : recommencer"));
    }

    @ExceptionHandler(RessortManquantException.class)
    ResponseEntity<Map<String, Object>> sansRessort(RessortManquantException e) {
        return erreur(HttpStatus.FORBIDDEN, message(e.getMessage()));
    }

    @ExceptionHandler(ParametreInvalideException.class)
    ResponseEntity<Map<String, Object>> parametre(ParametreInvalideException e) {
        Map<String, Object> corps = message(e.getMessage());
        corps.put("champ", e.getChamp());
        return erreur(HttpStatus.BAD_REQUEST, corps);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> invalide(MethodArgumentNotValidException e) {
        Map<String, Object> details = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors().forEach(f -> details.putIfAbsent(f.getField(), f.getDefaultMessage()));
        Map<String, Object> corps = message("Requête invalide");
        corps.put("details", details);
        return erreur(HttpStatus.BAD_REQUEST, corps);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> illisible(HttpMessageNotReadableException e) {
        return erreur(HttpStatus.BAD_REQUEST, message("Corps de requête illisible (JSON attendu)"));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, Object>> typeIncorrect(MethodArgumentTypeMismatchException e) {
        Map<String, Object> corps = message("Paramètre invalide : " + e.getName());
        Class<?> type = e.getRequiredType();
        if (type != null && type.isEnum())
            corps.put("valeursAcceptees", Arrays.stream(type.getEnumConstants()).map(String::valueOf).toList());
        return erreur(HttpStatus.BAD_REQUEST, corps);
    }
}
