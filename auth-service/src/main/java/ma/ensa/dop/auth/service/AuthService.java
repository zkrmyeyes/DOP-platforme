package ma.ensa.dop.auth.service;

import org.springframework.transaction.annotation.Transactional;
import ma.ensa.dop.auth.Role;
import ma.ensa.dop.auth.dto.LoginRequest;
import ma.ensa.dop.auth.dto.RegisterRequest;
import ma.ensa.dop.auth.dto.UserResponse;
import ma.ensa.dop.auth.entity.User;
import ma.ensa.dop.auth.exception.EmailAlreadyUsedException;
import ma.ensa.dop.auth.exception.InvalidCredentialsException;
import ma.ensa.dop.auth.exception.MotDePasseIdentiqueException;
import ma.ensa.dop.auth.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {
    private final UserRepository users;
    private final PasswordEncoder encoder;

    public AuthService(UserRepository users, PasswordEncoder encoder) {
        this.users = users; this.encoder = encoder;
    }

    @Transactional
    public UserResponse register(RegisterRequest req) {
        String email = req.email().trim().toLowerCase();
        if (users.existsByEmail(email)) throw new EmailAlreadyUsedException();
        User saved = users.save(new User(email, encoder.encode(req.password()), Role.DECLARANT));
        return UserResponse.from(saved);
    }

    /** Compte inconnu, mot de passe faux ou compte désactivé (S48) : la même réponse, rien n'est révélé. */
    @Transactional(readOnly = true)
    public UserResponse login(LoginRequest req) {
        User user = users.findByEmail(req.email().trim().toLowerCase())
            .filter(u -> encoder.matches(req.password(), u.getPasswordHash()))
            .filter(User::isActif)
            .orElseThrow(InvalidCredentialsException::new);
        return UserResponse.from(user);
    }

    /** S48 - Remplace le mot de passe provisoire (jeton reçu à la connexion) ; la connexion continue ensuite. */
    @Transactional
    public UserResponse changerMotDePasseInitial(String email, String nouveau) {
        User user = users.findByEmail(email).filter(User::isActif).filter(User::isMotDePasseProvisoire)
            .orElseThrow(InvalidCredentialsException::new);
        if (encoder.matches(nouveau, user.getPasswordHash())) throw new MotDePasseIdentiqueException();
        user.changerMotDePasse(encoder.encode(nouveau));
        return UserResponse.from(user);
    }
}
