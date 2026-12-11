package ma.ensa.dop.notification.service;

import java.util.Locale;

/**
 * L'utilisateur connecté, tel que l'atteste son jeton : son adresse (claim "sub") et, pour un magistrat seulement,
 * son ressort (S32 : notifications adressées à tous les magistrats d'un ressort ; null sinon).
 */
public record Destinataire(String email, String ressort) {
    public Destinataire {
        email = email.trim().toLowerCase(Locale.ROOT);
    }
}
