package ma.ensa.dop.auth.dto;

/**
 * S48 - Compte créé et son mot de passe provisoire, affiché UNE seule fois à l'administrateur qui le transmet à
 * l'intéressé par un canal sûr. Il n'est jamais stocké en clair ni journalisé ; il doit être changé à la première
 * connexion.
 */
public record CreationCompteResponse(UserResponse utilisateur, String motDePasseProvisoire) {
    @Override
    public String toString() { return "CreationCompteResponse[utilisateur=" + utilisateur + ", motDePasseProvisoire=***]"; }
}
