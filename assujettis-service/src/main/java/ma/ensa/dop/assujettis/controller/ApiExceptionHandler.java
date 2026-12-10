package ma.ensa.dop.assujettis.controller;

import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import ma.ensa.dop.assujettis.exception.AssujettiIntrouvableException;
import ma.ensa.dop.assujettis.exception.CsvImportException;
import ma.ensa.dop.assujettis.exception.InvalidFileException;
import ma.ensa.dop.assujettis.exception.ListeDejaValideeException;
import ma.ensa.dop.assujettis.exception.ListeIntrouvableException;
import ma.ensa.dop.assujettis.exception.RessortManquantException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Traduit les erreurs métier de assujettis-service en réponses HTTP (jamais de valeur saisie dans les messages). */
@RestControllerAdvice
public class ApiExceptionHandler {

    /** CSV lisible mais lignes invalides : 422, rien n'est importé. */
    /** S74 / S54 - Magistrat sans ressort affecté : tableau de bord refusé, avec l'explication. */
    @ExceptionHandler(RessortManquantException.class)
    ResponseEntity<Map<String, String>> sansRessort(RessortManquantException e) {
        return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(CsvImportException.class)
    ResponseEntity<Map<String, Object>> csvInvalide(CsvImportException e) {
        List<Map<String, Object>> details = e.getErreurs().stream()
            .map(r -> Map.<String, Object>of("ligne", r.ligne(), "champ", r.champ(), "message", r.message()))
            .toList();
        return ResponseEntity.unprocessableEntity().body(Map.of("error", "Import CSV refusé", "details", details));
    }

    /** Fichier inutilisable (vide, mauvaise extension, colonnes manquantes...). */
    @ExceptionHandler(InvalidFileException.class)
    ResponseEntity<Map<String, String>> fichierInvalide(InvalidFileException e) {
        return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, String>> tropGros() {
        return ResponseEntity.status(413).body(Map.of("error", "Fichier trop volumineux (2 Mo maximum)"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> invalide(MethodArgumentNotValidException e) {
        List<Map<String, String>> details = e.getBindingResult().getFieldErrors().stream()
            .map(f -> Map.of("champ", f.getField(), "message", String.valueOf(f.getDefaultMessage()))).toList();
        return ResponseEntity.badRequest().body(Map.of("error", "Données invalides", "details", details));
    }

    /** Paramètres de requête invalides (ex. jours > 365 : @Max) -> 400. */
    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<Map<String, Object>> parametreInvalide(ConstraintViolationException e) {
        List<Map<String, String>> details = e.getConstraintViolations().stream()
            .map(v -> Map.of("champ", String.valueOf(v.getPropertyPath()), "message", String.valueOf(v.getMessage())))
            .toList();
        return ResponseEntity.badRequest().body(Map.of("error", "Paramètre invalide", "details", details));
    }

    /** Corps illisible ; pour un code inconnu (catégorie, ressort), la réponse liste les valeurs acceptées. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> illisible(HttpMessageNotReadableException e) {
        if (e.getCause() instanceof InvalidFormatException f && f.getTargetType() != null && f.getTargetType().isEnum()) {
            String champ = f.getPath().isEmpty() ? "?" : f.getPath().get(f.getPath().size() - 1).getFieldName();
            return ResponseEntity.badRequest().body(Map.of("error", "Données invalides", "details", List.of(Map.of(
                "champ", String.valueOf(champ),
                "message", "valeur inconnue, valeurs acceptées : " + valeurs(f.getTargetType())))));
        }
        return ResponseEntity.badRequest().body(Map.of("error", "Corps de requête invalide"));
    }

    private static String valeurs(Class<?> enumeration) {
        return Arrays.stream(enumeration.getEnumConstants()).map(String::valueOf).collect(Collectors.joining(", "));
    }

    /** Paramètre de type incorrect (ex. ?categorie=INCONNUE) -> 400. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, Object>> typeInvalide(MethodArgumentTypeMismatchException e) {
        String message = e.getRequiredType() != null && e.getRequiredType().isEnum()
            ? "valeur inconnue, valeurs acceptées : " + valeurs(e.getRequiredType())
            : "valeur invalide";
        return ResponseEntity.badRequest().body(Map.of("error", "Paramètre invalide",
            "details", List.of(Map.of("champ", e.getName(), "message", message))));
    }

    @ExceptionHandler({AssujettiIntrouvableException.class, ListeIntrouvableException.class})
    ResponseEntity<Map<String, String>> introuvable(RuntimeException e) {
        return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(ListeDejaValideeException.class)
    ResponseEntity<Map<String, String>> dejaValidee(ListeDejaValideeException e) {
        return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
    }
}
