package ma.ensa.dop.auth.controller;

import jakarta.validation.Valid;
import ma.ensa.dop.auth.dto.LoginRequest;
import ma.ensa.dop.auth.dto.LoginResponse;
import ma.ensa.dop.auth.dto.MotDePasseInitialRequest;
import ma.ensa.dop.auth.dto.RegisterRequest;
import ma.ensa.dop.auth.dto.UserResponse;
import ma.ensa.dop.auth.security.MfaPolicy;
import ma.ensa.dop.auth.dto.MotDePasseOublieRequest;
import ma.ensa.dop.auth.dto.ReinitialisationRequest;
import ma.ensa.dop.auth.service.AuthService;
import ma.ensa.dop.auth.service.ReinitialisationService;
import ma.ensa.dop.auth.service.JwtService;
import ma.ensa.dop.auth.service.MfaService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
public class UserController {
    private final AuthService service;
    private final JwtService jwt;
    private final MfaService mfa;
    private final MfaPolicy mfaPolicy;

    private final ReinitialisationService reinitialisation;

    public UserController(AuthService service, JwtService jwt, MfaService mfa, MfaPolicy mfaPolicy,
                          ReinitialisationService reinitialisation) {
        this.reinitialisation = reinitialisation;
        this.service = service;
        this.jwt = jwt;
        this.mfa = mfa;
        this.mfaPolicy = mfaPolicy;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@Valid @RequestBody RegisterRequest req) {
        return service.register(req);
    }

    /**
     * Avec MFA : défi {@code mfaRequired} + jeton intermédiaire. Sans MFA : jeton d'accès, sauf pour un rôle à MFA
     * obligatoire (S64 : magistrat, administrateur) qui reçoit {@code mfaSetupRequired} + un jeton d'enrôlement.
     */
    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req) {
        UserResponse u = service.login(req);
        if (Boolean.TRUE.equals(u.motDePasseProvisoire()))     // S48 : compte créé par un administrateur
            return LoginResponse.passwordChangeRequired(jwt.generateMotDePasseToken(u.email()), jwt.motDePasseTtlSeconds());
        return etapeSuivante(u);
    }

    /**
     * S48 - Mot de passe définitif choisi à la première connexion d'un compte créé par un administrateur ; la
     * connexion continue (défi ou enrôlement MFA selon le rôle, sinon jeton d'accès).
     */
    @PostMapping("/mot-de-passe/initial")
    public LoginResponse motDePasseInitial(@Valid @RequestBody MotDePasseInitialRequest req) {
        return etapeSuivante(service.changerMotDePasseInitial(jwt.emailFromMotDePasseToken(req.mfaToken()),
            req.nouveauMotDePasse()));
    }

    /**
     * S68 - Demande d'un lien de réinitialisation : 202 dans tous les cas (compte inconnu ou désactivé compris),
     * pour ne pas révéler quels comptes existent. Le lien part par courriel (notification-service).
     */
    @PostMapping("/mot-de-passe/oubli")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void motDePasseOublie(@Valid @RequestBody MotDePasseOublieRequest req,
                                 jakarta.servlet.http.HttpServletRequest http) {
        reinitialisation.demander(req.email())
            .ifPresent(id -> http.setAttribute(ma.ensa.dop.commons.journal.JournalAccesFilter.ATTRIBUT_DETAILS, "compte " + id));
    }

    /** S68 - Nouveau mot de passe avec le jeton du lien (usage unique). La connexion se fait ensuite normalement. */
    @PostMapping("/mot-de-passe/reinitialisation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reinitialiser(@Valid @RequestBody ReinitialisationRequest req,
                              jakarta.servlet.http.HttpServletRequest http) {
        Long id = reinitialisation.reinitialiser(req.jeton(), req.nouveauMotDePasse());
        http.setAttribute(ma.ensa.dop.commons.journal.JournalAccesFilter.ATTRIBUT_DETAILS, "compte " + id);
    }

    private LoginResponse etapeSuivante(UserResponse u) {
        if (mfa.isEnabled(u.id()))
            return LoginResponse.mfaChallenge(jwt.generateMfaToken(u.email()), jwt.mfaTtlSeconds());
        if (mfaPolicy.obligatoirePour(u.role()))
            return LoginResponse.mfaSetupRequired(jwt.generateEnrolementToken(u.email()), jwt.enrolementTtlSeconds());
        return LoginResponse.token(jwt.generate(u.email(), u.role(), u.ressort()), jwt.ttlSeconds());
    }
}
