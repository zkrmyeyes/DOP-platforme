package ma.ensa.dop.auth.service;

import ma.ensa.dop.auth.Ressort;
import ma.ensa.dop.auth.Role;
import ma.ensa.dop.auth.dto.CreationCompteRequest;
import ma.ensa.dop.auth.dto.CreationCompteResponse;
import ma.ensa.dop.auth.dto.UserResponse;
import ma.ensa.dop.auth.entity.User;
import ma.ensa.dop.auth.exception.EmailAlreadyUsedException;
import ma.ensa.dop.auth.exception.NotMagistratException;
import ma.ensa.dop.auth.exception.RessortInvalideException;
import ma.ensa.dop.auth.exception.SelfMfaResetException;
import ma.ensa.dop.auth.exception.SelfRoleChangeException;
import ma.ensa.dop.auth.exception.SelfStatusChangeException;
import ma.ensa.dop.auth.exception.UserNotFoundException;
import ma.ensa.dop.auth.repository.UserRepository;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;

@Service
public class UserAdminService {
    private final UserRepository users;
    private final MfaService mfa;

    private final PasswordEncoder encoder;
    private final SecureRandom aleatoire = new SecureRandom();

    /** Sans caractères ambigus (0/O, 1/l/I) : le mot de passe provisoire est recopié par une personne. */
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
    private static final int LONGUEUR_PROVISOIRE = 16;

    private final java.time.Clock clock;
    private final java.time.Duration dureeProvisoire;

    public UserAdminService(UserRepository users, MfaService mfa, PasswordEncoder encoder, java.time.Clock clock,
                            @org.springframework.beans.factory.annotation.Value("${dop.comptes.provisoire-duree-heures:72}") long heures) {
        this.users = users;
        this.mfa = mfa;
        this.encoder = encoder;
        this.clock = clock;
        this.dureeProvisoire = java.time.Duration.ofHours(heures);
    }

    /** S48 - Comptes avec leur état (actif, mot de passe provisoire, double authentification). */
    @Transactional(readOnly = true)
    public List<UserResponse> listUsers() {
        return users.findAll(Sort.by("email")).stream()
            .map(u -> UserResponse.pourAdministrateur(u, mfa.isEnabled(u.getId()))).toList();
    }

    /**
     * S48 - Création d'un compte par l'administrateur, avec un mot de passe provisoire aléatoire (96 bits environ)
     * renvoyé une seule fois, à changer à la première connexion. Un magistrat reçoit son ressort dès la création.
     */
    @Transactional
    public CreationCompteResponse creer(CreationCompteRequest req) {
        if ((req.role() == Role.MAGISTRAT) != (req.ressort() != null)) throw new RessortInvalideException();
        String email = req.email().trim().toLowerCase(Locale.ROOT);
        if (users.existsByEmail(email)) throw new EmailAlreadyUsedException();
        String provisoire = motDePasseProvisoire();
        User u = new User(email, "", req.role());
        u.definirMotDePasseProvisoire(encoder.encode(provisoire), clock.instant().plus(dureeProvisoire));
        if (req.ressort() != null) u.assignRessort(req.ressort());
        return new CreationCompteResponse(UserResponse.pourAdministrateur(users.save(u), false), provisoire);
    }

    /**
     * S48 - Désactivation (connexion refusée, jetons existants valables jusqu'à leur expiration, 15 min au plus)
     * ou réactivation. Jamais sur son propre compte.
     */
    @Transactional
    public UserResponse changerStatut(Long userId, boolean actif, String currentAdminEmail) {
        User user = users.findById(userId).orElseThrow(UserNotFoundException::new);
        if (user.getEmail().equalsIgnoreCase(currentAdminEmail)) throw new SelfStatusChangeException();
        user.setActif(actif);
        return UserResponse.pourAdministrateur(user, mfa.isEnabled(user.getId()));
    }

    /**
     * S68 - Réinitialisation par l'administrateur (mot de passe oublié sans courriel, compte compromis) : nouveau
     * mot de passe provisoire, montré une fois, valable {@code dop.comptes.provisoire-duree-heures} ; l'utilisateur
     * en choisit un autre à sa connexion. Le MFA est conservé. Jamais sur son propre compte.
     */
    @Transactional
    public CreationCompteResponse reinitialiserMotDePasse(Long userId, String currentAdminEmail) {
        User user = users.findById(userId).orElseThrow(UserNotFoundException::new);
        if (user.getEmail().equalsIgnoreCase(currentAdminEmail)) throw new ma.ensa.dop.auth.exception.SelfPasswordResetException();
        String provisoire = motDePasseProvisoire();
        user.definirMotDePasseProvisoire(encoder.encode(provisoire), clock.instant().plus(dureeProvisoire));
        return new CreationCompteResponse(UserResponse.pourAdministrateur(user, mfa.isEnabled(user.getId())), provisoire);
    }

    private String motDePasseProvisoire() {
        StringBuilder sb = new StringBuilder(LONGUEUR_PROVISOIRE);
        for (int i = 0; i < LONGUEUR_PROVISOIRE; i++) sb.append(ALPHABET.charAt(aleatoire.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    @Transactional
    public UserResponse assignRole(Long userId, Role newRole, String currentAdminEmail) {
        User user = users.findById(userId).orElseThrow(UserNotFoundException::new);
        if (user.getEmail().equalsIgnoreCase(currentAdminEmail)) throw new SelfRoleChangeException();
        user.setRole(newRole);
        return UserResponse.pourAdministrateur(users.save(user), mfa.isEnabled(user.getId()));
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
        return UserResponse.pourAdministrateur(user, mfa.isEnabled(user.getId()));
    }
}
