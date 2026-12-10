package ma.ensa.dop.commons.parametres;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import ma.ensa.dop.commons.journal.JournalAccesFilter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * S73 - Paramètres légaux du service (chemin : dop.parametres-legaux.chemin).
 * GET : tout utilisateur connecté (ce sont les délais de la loi) ; PUT : administrateur uniquement.
 * Chaque modification est tracée dans le journal d'audit avec l'ancienne et la nouvelle valeur
 * (action PARAMETRE_LEGAL, voir JournalAccesFilter).
 */
@RestController
@RequestMapping("${dop.parametres-legaux.chemin}")
public class ParametresLegauxController {
    private final ParametresLegaux parametres;

    public ParametresLegauxController(ParametresLegaux parametres) { this.parametres = parametres; }

    @GetMapping
    @PreAuthorize("isAuthenticated()")   // S54 : règle explicite, consultation par tout utilisateur connecté
    public List<ParametreLegalResponse> lister() { return parametres.lister(); }

    @PutMapping("/{code}")
    @PreAuthorize("hasRole('ADMIN')")
    public ParametreLegalResponse modifier(@PathVariable String code, @Valid @RequestBody ModificationParametre req,
                                           Authentication auth, HttpServletRequest requete) {
        ParametresLegaux.Modification m = parametres.modifier(code, req.valeur(), auth.getName().trim().toLowerCase(Locale.ROOT));
        requete.setAttribute(JournalAccesFilter.ATTRIBUT_DETAILS,
            code + " : " + m.ancienneValeur() + " -> " + req.valeur() + " " + m.parametre().unite().libelle());
        return m.parametre();
    }

    @ExceptionHandler(ParametreInconnuException.class)
    ResponseEntity<Map<String, String>> inconnu(ParametreInconnuException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(ValeurParametreInvalideException.class)
    ResponseEntity<Map<String, String>> horsBornes(ValeurParametreInvalideException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler({OptimisticLockingFailureException.class, DataIntegrityViolationException.class})
    ResponseEntity<Map<String, String>> concurrence() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
            .body(Map.of("error", "Paramètre modifié au même moment par ailleurs : le recharger puis recommencer"));
    }
}
