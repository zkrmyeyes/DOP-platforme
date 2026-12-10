package ma.ensa.dop.declaration.controller;

import ma.ensa.dop.declaration.exception.BienMobilierNotFoundException;
import ma.ensa.dop.declaration.exception.BeneficiaireNotFoundException;
import ma.ensa.dop.declaration.exception.BienNotFoundException;
import ma.ensa.dop.declaration.exception.ChampInvalideException;
import ma.ensa.dop.declaration.exception.DeclarationIncompleteException;
import ma.ensa.dop.declaration.exception.DeclarationInitialeDejaSoumiseException;
import ma.ensa.dop.declaration.exception.LimiteBeneficiairesAtteinteException;
import ma.ensa.dop.declaration.exception.BrouillonDejaExistantException;
import ma.ensa.dop.declaration.exception.ConflitVersionException;
import ma.ensa.dop.declaration.exception.DeclarationNotFoundException;
import ma.ensa.dop.declaration.exception.DeclarationVerrouilleeException;
import ma.ensa.dop.declaration.exception.DepotNonAutoriseException;
import ma.ensa.dop.declaration.exception.ServiceIndisponibleException;
import ma.ensa.dop.declaration.exception.RessortManquantException;
import ma.ensa.dop.declaration.exception.LimiteBiensAtteinteException;
import ma.ensa.dop.declaration.exception.LimiteBiensMobiliersAtteinteException;
import ma.ensa.dop.declaration.exception.LimiteRevenusAtteinteException;
import ma.ensa.dop.declaration.exception.RevenuNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);


    @ExceptionHandler(DeclarationNotFoundException.class)
    ResponseEntity<Map<String, String>> introuvable() {
        return ResponseEntity.status(404).body(Map.of("error", "Déclaration introuvable"));
    }

    // ===== AJOUTÉ (DODP-25) =====
    @ExceptionHandler(BienNotFoundException.class)
    ResponseEntity<Map<String, String>> bienIntrouvable() {
        return ResponseEntity.status(404).body(Map.of("error", "Bien introuvable"));
    }

    @ExceptionHandler(LimiteBiensAtteinteException.class)
    ResponseEntity<Map<String, String>> limiteBiens() {
        return ResponseEntity.status(409).body(Map.of("error", "Nombre maximum de biens atteint pour cette déclaration"));
    }
    // ===== FIN AJOUT =====

    // ===== AJOUTÉ (DODP-27) =====
    @ExceptionHandler(RevenuNotFoundException.class)
    ResponseEntity<Map<String, String>> revenuIntrouvable() {
        return ResponseEntity.status(404).body(Map.of("error", "Revenu introuvable"));
    }

    @ExceptionHandler(LimiteRevenusAtteinteException.class)
    ResponseEntity<Map<String, String>> limiteRevenus() {
        return ResponseEntity.status(409).body(Map.of("error", "Nombre maximum de revenus atteint pour cette déclaration"));
    }
    // ===== FIN AJOUT =====

    // ===== AJOUTÉ (DODP-26) =====
    @ExceptionHandler(BienMobilierNotFoundException.class)
    ResponseEntity<Map<String, String>> bienMobilierIntrouvable() {
        return ResponseEntity.status(404).body(Map.of("error", "Bien mobilier introuvable"));
    }

    @ExceptionHandler(LimiteBiensMobiliersAtteinteException.class)
    ResponseEntity<Map<String, String>> limiteBiensMobiliers() {
        return ResponseEntity.status(409).body(Map.of("error", "Nombre maximum de biens mobiliers atteint pour cette déclaration"));
    }
    // ===== FIN AJOUT =====

    // ===== AJOUTÉ (DODP-28) =====
    @ExceptionHandler(BeneficiaireNotFoundException.class)
    ResponseEntity<Map<String, String>> beneficiaireIntrouvable() {
        return ResponseEntity.status(404).body(Map.of("error", "Bénéficiaire introuvable"));
    }

    @ExceptionHandler(LimiteBeneficiairesAtteinteException.class)
    ResponseEntity<Map<String, String>> limiteBeneficiaires() {
        return ResponseEntity.status(409).body(Map.of("error", "Nombre maximum de bénéficiaires atteint pour cette déclaration"));
    }

    /** Règle métier sur un champ : même format de réponse que la validation des champs. */
    @ExceptionHandler(ChampInvalideException.class)
    ResponseEntity<Map<String, Object>> champInvalide(ChampInvalideException e) {
        return ResponseEntity.badRequest().body(Map.of("error", "Données invalides",
            "details", List.of(Map.of("champ", e.getChamp(), "message", e.getMessage()))));
    }
    // ===== FIN AJOUT =====

    // ===== AJOUTÉ (DODP-29 / DODP-30) =====
    /** 422 : la demande est correcte mais la déclaration n'est pas encore complète. */
    @ExceptionHandler(DeclarationIncompleteException.class)
    ResponseEntity<Map<String, Object>> incomplete(DeclarationIncompleteException e) {
        return ResponseEntity.unprocessableEntity().body(Map.of(
            "error", "Déclaration incomplète : complétez les éléments indiqués avant de la soumettre",
            "details", e.getManquants()));
    }

    @ExceptionHandler(DeclarationInitialeDejaSoumiseException.class)
    ResponseEntity<Map<String, String>> initialeDejaSoumise() {
        return ResponseEntity.status(409).body(Map.of(
            "error", "Une déclaration initiale a déjà été soumise : pour la mettre à jour, déposez un renouvellement"));
    }
    // ===== FIN AJOUT =====

    /** S70 - Hors liste (403) ou liste pas encore validée (409). */
    @ExceptionHandler(DepotNonAutoriseException.class)
    ResponseEntity<Map<String, String>> depotNonAutorise(DepotNonAutoriseException e) {
        return ResponseEntity.status(e.getStatut()).body(Map.of("error", e.getMessage()));
    }

    /** S26 - Magistrat sans ressort affecté : aucune déclaration ne lui est accessible. */
    @ExceptionHandler(RessortManquantException.class)
    ResponseEntity<Map<String, String>> sansRessort(RessortManquantException e) {
        return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(ServiceIndisponibleException.class)
    ResponseEntity<Map<String, String>> indisponible(ServiceIndisponibleException e) {
        log.warn("Dépendance indisponible : {}", e.getMessage());
        return ResponseEntity.status(503).body(Map.of(
            "error", "Service momentanément indisponible, réessayez dans quelques instants"));
    }

    @ExceptionHandler(BrouillonDejaExistantException.class)
    ResponseEntity<Map<String, Object>> brouillonExistant(BrouillonDejaExistantException e) {
        // On renvoie l'id du brouillon existant : le front peut proposer "reprendre ce brouillon".
        return ResponseEntity.status(409).body(Map.of(
            "error", "Un brouillon de ce type existe déjà : reprenez-le",
            "declarationId", e.getDeclarationId()));
    }

    @ExceptionHandler(DeclarationVerrouilleeException.class)
    ResponseEntity<Map<String, String>> verrouillee() {
        return ResponseEntity.status(409).body(Map.of("error", "La déclaration est soumise : modification impossible"));
    }

    @ExceptionHandler({ConflitVersionException.class, ObjectOptimisticLockingFailureException.class})
    ResponseEntity<Map<String, String>> conflit() {
        return ResponseEntity.status(409).body(Map.of(
            "error", "Le brouillon a été modifié ailleurs : rechargez-le avant de continuer"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, Object>> invalide(MethodArgumentNotValidException e) {
        // Seulement le nom du champ et le message, jamais la valeur saisie.
        List<Map<String, String>> details = e.getBindingResult().getFieldErrors().stream()
            .map(f -> Map.of("champ", f.getField(), "message", String.valueOf(f.getDefaultMessage()))).toList();
        return ResponseEntity.badRequest().body(Map.of("error", "Données invalides", "details", details));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, String>> illisible() {
        return ResponseEntity.badRequest().body(Map.of(
            "error", "Corps de requête invalide (type inconnu ? valeurs acceptées : INITIALE, RENOUVELLEMENT, CESSATION)"));
    }
}
