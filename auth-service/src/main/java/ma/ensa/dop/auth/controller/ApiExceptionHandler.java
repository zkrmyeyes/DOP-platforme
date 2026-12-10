package ma.ensa.dop.auth.controller;

import ma.ensa.dop.auth.exception.EmailAlreadyUsedException;
import ma.ensa.dop.auth.exception.MotDePasseIdentiqueException;
import ma.ensa.dop.auth.exception.RessortInvalideException;
import ma.ensa.dop.auth.exception.SelfStatusChangeException;
import ma.ensa.dop.auth.exception.InvalidCredentialsException;
import ma.ensa.dop.auth.exception.MfaInvalidCodeException;
import ma.ensa.dop.auth.exception.MfaLockedException;
import ma.ensa.dop.auth.exception.MfaObligatoireException;
import ma.ensa.dop.auth.exception.MfaStateException;
import ma.ensa.dop.auth.exception.NotMagistratException;
import ma.ensa.dop.auth.exception.SelfMfaResetException;
import ma.ensa.dop.auth.exception.SelfRoleChangeException;
import ma.ensa.dop.auth.exception.UserNotFoundException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(EmailAlreadyUsedException.class)
    ResponseEntity<Map<String, String>> conflict() {
        return ResponseEntity.status(409).body(Map.of("error", "Inscription impossible avec cet email"));
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    ResponseEntity<Map<String, String>> unauthorized() {
        return ResponseEntity.status(401).body(Map.of("error", "Identifiants invalides"));
    }

    @ExceptionHandler(SelfStatusChangeException.class)
    ResponseEntity<Map<String, String>> selfStatus() {
        return ResponseEntity.status(409).body(Map.of("error", "Vous ne pouvez pas désactiver votre propre compte"));
    }

    @ExceptionHandler(RessortInvalideException.class)
    ResponseEntity<Map<String, String>> ressortInvalide() {
        return ResponseEntity.badRequest().body(Map.of("error", "Un ressort est exigé pour un magistrat, et seulement pour lui"));
    }

    @ExceptionHandler(MotDePasseIdentiqueException.class)
    ResponseEntity<Map<String, String>> motDePasseIdentique() {
        return ResponseEntity.badRequest().body(Map.of("error", "Choisissez un mot de passe différent du précédent"));
    }

    @ExceptionHandler(ma.ensa.dop.auth.exception.LienReinitialisationInvalideException.class)
    ResponseEntity<Map<String, String>> lienInvalide() {
        return ResponseEntity.badRequest().body(Map.of("error", "Lien de réinitialisation invalide ou expiré. Faites une nouvelle demande."));
    }

    @ExceptionHandler(ma.ensa.dop.auth.exception.MotDePasseProvisoireExpireException.class)
    ResponseEntity<Map<String, String>> provisoireExpire() {
        return ResponseEntity.status(401).body(Map.of("error",
            "Mot de passe provisoire expiré. Demandez-en un nouveau à l'administrateur ou utilisez « Mot de passe oublié »."));
    }

    @ExceptionHandler(ma.ensa.dop.auth.exception.SelfPasswordResetException.class)
    ResponseEntity<Map<String, String>> selfPassword() {
        return ResponseEntity.status(409).body(Map.of("error", "Vous ne pouvez pas réinitialiser votre propre mot de passe ici"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, String>> invalid() {
        return ResponseEntity.badRequest().body(Map.of("error", "Données invalides"));
    }

    @ExceptionHandler(UserNotFoundException.class)
    ResponseEntity<Map<String, String>> notFound() {
        return ResponseEntity.status(404).body(Map.of("error", "Utilisateur introuvable"));
    }

    @ExceptionHandler(SelfRoleChangeException.class)
    ResponseEntity<Map<String, String>> selfChange() {
        return ResponseEntity.status(409).body(Map.of("error", "Vous ne pouvez pas modifier votre propre rôle"));
    }

    @ExceptionHandler(NotMagistratException.class)
    ResponseEntity<Map<String, String>> notMagistrat() {
        return ResponseEntity.status(409).body(Map.of("error", "Un ressort ne peut être assigné qu'à un magistrat"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, String>> unreadable() {
        return ResponseEntity.badRequest().body(Map.of("error", "Corps de requête invalide (rôle inconnu ?)"));
    }

    // ---- MFA ----

    @ExceptionHandler(MfaInvalidCodeException.class)
    ResponseEntity<Map<String, String>> mfaInvalidCode() {
        return ResponseEntity.status(401).body(Map.of("error", "Code MFA invalide"));
    }

    @ExceptionHandler(MfaLockedException.class)
    ResponseEntity<Map<String, String>> mfaLocked() {
        return ResponseEntity.status(429).header("Retry-After", "900")
            .body(Map.of("error", "Trop de tentatives, réessayez plus tard"));
    }

    @ExceptionHandler(MfaStateException.class)
    ResponseEntity<Map<String, String>> mfaState() {
        return ResponseEntity.status(409).body(Map.of("error", "Opération MFA impossible dans l'état actuel"));
    }

    @ExceptionHandler(MfaObligatoireException.class)
    ResponseEntity<Map<String, String>> mfaObligatoire() {
        return ResponseEntity.status(409).body(Map.of("error", "La double authentification est obligatoire pour ce rôle"));
    }

    @ExceptionHandler(SelfMfaResetException.class)
    ResponseEntity<Map<String, String>> selfMfaReset() {
        return ResponseEntity.status(409)
            .body(Map.of("error", "Vous ne pouvez pas réinitialiser votre propre double authentification"));
    }
}
