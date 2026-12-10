package ma.ensa.dop.auth.config;

import ma.ensa.dop.auth.repository.MfaCredentialRepository;
import ma.ensa.dop.auth.repository.UserRepository;
import ma.ensa.dop.auth.security.MfaPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** Utilisé par l'authentification HTTP Basic (mot de passe seul). */
@Service
public class DopUserDetailsService implements UserDetailsService {

    private final UserRepository users;
    private final MfaCredentialRepository mfaCredentials;
    private final MfaPolicy mfaPolicy;

    public DopUserDetailsService(UserRepository users, MfaCredentialRepository mfaCredentials, MfaPolicy mfaPolicy) {
        this.users = users;
        this.mfaCredentials = mfaCredentials;
        this.mfaPolicy = mfaPolicy;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        return users.findByEmail(email.trim().toLowerCase())
            .map(u -> {
                List<GrantedAuthority> authorities = new ArrayList<>();
                authorities.add(new SimpleGrantedAuthority("ROLE_" + u.getRole().name()));
                if (u.getRessort() != null)
                    authorities.add(new SimpleGrantedAuthority("RESSORT_" + u.getRessort().name()));

                // Un compte protégé par MFA ne doit jamais s'authentifier avec le seul mot de passe :
                // il doit passer par /auth/login + /auth/mfa/verify puis utiliser le jeton Bearer.
                // S64 : un rôle à MFA obligatoire non encore enrôlé non plus (enrôlement forcé via /auth/login).
                boolean motDePasseSeulInterdit = mfaPolicy.obligatoirePour(u.getRole())
                    || mfaCredentials.existsByUserIdAndEnabledTrue(u.getId());

                return org.springframework.security.core.userdetails.User
                    .withUsername(u.getEmail())
                    .password(u.getPasswordHash())
                    .authorities(authorities)
                    .disabled(motDePasseSeulInterdit || !u.isActif() || u.isMotDePasseProvisoire())   // S48
                    .build();
            })
            .orElseThrow(() -> new UsernameNotFoundException("Utilisateur introuvable"));
    }
}
