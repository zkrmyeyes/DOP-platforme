package ma.ensa.dop.notification.courriel;

/** Envoi d'un courriel doublant une notification (S37, S38, S71). */
public interface EnvoiCourriel {
    void envoyer(String destinataire, String sujet, String texte);

    /** Adresse masquée pour les journaux : "s***@test.ma". Jamais l'adresse complète dans les logs. */
    static String masquer(String email) {
        int at = email.indexOf('@');
        if (at <= 0) return "***";
        return email.charAt(0) + "***" + email.substring(at);
    }
}
