package ma.ensa.dop.auth.service;

import ma.ensa.dop.auth.Ressort;
import ma.ensa.dop.auth.Role;
import ma.ensa.dop.auth.dto.UserResponse;
import ma.ensa.dop.auth.entity.User;
import ma.ensa.dop.auth.exception.NotMagistratException;
import ma.ensa.dop.auth.exception.SelfMfaResetException;
import ma.ensa.dop.auth.exception.SelfRoleChangeException;
import ma.ensa.dop.auth.exception.UserNotFoundException;
import ma.ensa.dop.auth.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UserAdminService {
    private final UserRepository users;
    private final MfaService mfa;

    public UserAdminService(UserRepository users, MfaService mfa) {
        this.users = users;
        this.mfa = mfa;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        return users.findAll().stream().map(UserResponse::from).toList();
    }

    @Transactional
    public UserResponse assignRole(Long userId, Role newRole, String currentAdminEmail) {
        User user = users.findById(userId).orElseThrow(UserNotFoundException::new);
        if (user.getEmail().equalsIgnoreCase(currentAdminEmail)) throw new SelfRoleChangeException();
        user.setRole(newRole);
        return UserResponse.from(users.save(user));
    }

    /**
     * S64 - Réinitialise la double authentification d'un autre utilisateur (appareil perdu) : à sa prochaine
     * connexion, un magistrat ou un administrateur devra se réenrôler. Jamais sur son propre compte : un jeton
     * d'administrateur volé ne doit pas suffire à retirer le second facteur de ce compte.
     */
    @Transactional
    public void reinitialiserMfa(Long userId, String currentAdminEmail) {
        User user = users.findById(userId).orElseThrow(UserNotFoundException::new);
        if (user.getEmail().equalsIgnoreCase(currentAdminEmail)) throw new SelfMfaResetException();
        mfa.reinitialiser(user.getId());
    }

    @Transactional
    public UserResponse assignRessort(Long userId, Ressort ressort) {
        User user = users.findById(userId).orElseThrow(UserNotFoundException::new);
        if (user.getRole() != Role.MAGISTRAT) throw new NotMagistratException();
        user.assignRessort(ressort);
        return UserResponse.from(user);
    }
}
