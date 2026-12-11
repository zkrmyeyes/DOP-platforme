package ma.ensa.dop.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * S32 - Notification adressée à TOUS les magistrats d'un ressort (ex. écarts détectés sur un dossier de ce ressort).
 * notification-service ne connaît pas les comptes des magistrats : chacun en reçoit sa copie personnelle
 * ({@link Notification}, lue ou non pour lui seul) quand il consulte ses notifications, d'après le ressort de son
 * jeton. Aucun contenu métier : numéro de dépôt et nombre d'écarts seulement. La clé métier rend la réception de
 * l'annonce idempotente.
 */
@Entity
@Table(name = "notifications_ressort", indexes = @Index(name = "idx_notification_ressort", columnList = "ressort"))
public class NotificationRessort {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 80)
    private String cle;

    @Column(nullable = false, length = 30)
    private String ressort;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private TypeNotification type;

    @Column(nullable = false, length = 120)
    private String titre;

    @Column(nullable = false, length = 600)
    private String message;

    @Column(length = 120)
    private String lien;

    @Column(nullable = false)
    private Instant creeLe;

    protected NotificationRessort() { }

    public NotificationRessort(String cle, String ressort, TypeNotification type, String titre, String message,
                               String lien, Instant creeLe) {
        this.cle = cle;
        this.ressort = ressort;
        this.type = type;
        this.titre = titre;
        this.message = message;
        this.lien = lien;
        this.creeLe = creeLe;
    }

    public Long getId() { return id; }
    public String getCle() { return cle; }
    public String getRessort() { return ressort; }
    public TypeNotification getType() { return type; }
    public String getTitre() { return titre; }
    public String getMessage() { return message; }
    public String getLien() { return lien; }
    public Instant getCreeLe() { return creeLe; }
}
