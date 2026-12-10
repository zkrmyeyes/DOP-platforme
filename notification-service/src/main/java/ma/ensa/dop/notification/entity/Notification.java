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
 * Notification du centre de notifications (S49) : destinataire, titre, message et lien vers l'espace concerné.
 * Aucun contenu métier : ni texte d'observation, ni patrimoine ; seulement des numéros de dépôt et des dates.
 * La clé métier ({@code cle}, ex. "observation:12") rend la réception d'une annonce idempotente.
 */
@Entity
@Table(name = "notifications", indexes = @Index(name = "idx_notification_destinataire", columnList = "destinataire"))
public class Notification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 80)
    private String cle;

    @Column(nullable = false, length = 254)
    private String destinataire;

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

    private Instant lueLe;

    protected Notification() { }

    public Notification(String cle, String destinataire, TypeNotification type, String titre, String message,
                        String lien, Instant creeLe) {
        this.cle = cle;
        this.destinataire = destinataire;
        this.type = type;
        this.titre = titre;
        this.message = message;
        this.lien = lien;
        this.creeLe = creeLe;
    }

    public void marquerLue(Instant quand) {
        if (lueLe == null) lueLe = quand;
    }

    public Long getId() { return id; }
    public String getCle() { return cle; }
    public String getDestinataire() { return destinataire; }
    public TypeNotification getType() { return type; }
    public String getTitre() { return titre; }
    public String getMessage() { return message; }
    public String getLien() { return lien; }
    public Instant getCreeLe() { return creeLe; }
    public Instant getLueLe() { return lueLe; }
}
