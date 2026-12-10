package ma.ensa.dop.auth.service;

import ma.ensa.dop.auth.dto.LienReinitialisation;
import ma.ensa.dop.auth.entity.JetonReinitialisation;
import ma.ensa.dop.auth.entity.User;
import ma.ensa.dop.auth.exception.LienReinitialisationInvalideException;
import ma.ensa.dop.auth.exception.MotDePasseIdentiqueException;
import ma.ensa.dop.auth.repository.JetonReinitialisationRepository;
import ma.ensa.dop.auth.repository.UserRepository;
import ma.ensa.dop.commons.evenements.PublicateurEvenements;
import ma.ensa.dop.commons.evenements.TopologieAmqp;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

/**
 * S68 - « Mot de passe oublié » : lien à usage unique et à durée limitée, envoyé par courriel (notification-service).
 * La demande répond toujours de la même façon, que le compte existe ou non (pas d'énumération des comptes).
 */
@Service
public class ReinitialisationService {
    /** Une seule demande par compte dans cet intervalle : évite d'inonder une boîte aux lettres. */
    static final Duration INTERVALLE_MIN = Duration.ofMinutes(2);

    private final UserRepository users;
    private final JetonReinitialisationRepository jetons;
    private final PasswordEncoder encoder;
    private final PublicateurEvenements publicateur;
    private final Clock clock;
    private final Duration duree;
    private final SecureRandom aleatoire = new SecureRandom();

    public ReinitialisationService(UserRepository users, JetonReinitialisationRepository jetons, PasswordEncoder encoder,
                                   PublicateurEvenements publicateur, Clock clock,
                                   @Value("${dop.comptes.reinitialisation-duree-minutes:30}") long minutes) {
        this.users = users;
        this.jetons = jetons;
        this.encoder = encoder;
        this.publicateur = publicateur;
        this.clock = clock;
        this.duree = Duration.ofMinutes(minutes);
    }

    /** Compte inconnu ou désactivé : rien ne se passe, et l'appelant ne le sait pas. */
    @Transactional
    public Optional<Long> demander(String email) {
        Instant maintenant = clock.instant();
        Optional<User> compte = users.findByEmail(email.trim().toLowerCase(Locale.ROOT)).filter(User::isActif);
        if (compte.isEmpty()) return Optional.empty();
        User user = compte.get();
        boolean recente = jetons.findTopByUtilisateurIdOrderByCreeLeDesc(user.getId())
            .filter(j -> j.getCreeLe().plus(INTERVALLE_MIN).isAfter(maintenant)).isPresent();
        if (recente) return Optional.of(user.getId());

        jetons.annulerPour(user.getId(), maintenant);
        byte[] octets = new byte[32];
        aleatoire.nextBytes(octets);
        String jeton = Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
        Instant expireLe = maintenant.plus(duree);
        jetons.save(new JetonReinitialisation(user.getId(), empreinte(jeton), maintenant, expireLe));
        // Même transaction : un lien n'est annoncé que s'il est enregistré (table d'envoi)
        publicateur.publier(TopologieAmqp.CLE_REINITIALISATION, new LienReinitialisation(user.getEmail(), jeton, expireLe));
        return Optional.of(user.getId());
    }

    /** Lien inconnu, expiré ou déjà utilisé, ou compte désactivé entre-temps : la même erreur. */
    @Transactional
    public Long reinitialiser(String jeton, String nouveau) {
        Instant maintenant = clock.instant();
        JetonReinitialisation j = jetons.findByEmpreinte(empreinte(jeton))
            .filter(x -> x.utilisable(maintenant))
            .orElseThrow(LienReinitialisationInvalideException::new);
        User user = users.findById(j.getUtilisateurId()).filter(User::isActif)
            .orElseThrow(LienReinitialisationInvalideException::new);
        if (encoder.matches(nouveau, user.getPasswordHash())) throw new MotDePasseIdentiqueException();
        user.changerMotDePasse(encoder.encode(nouveau));
        jetons.annulerPour(user.getId(), maintenant);     // ce lien et tout autre lien encore valable
        return user.getId();
    }

    static String empreinte(String jeton) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(jeton.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
