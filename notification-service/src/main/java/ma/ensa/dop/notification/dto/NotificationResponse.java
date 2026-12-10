package ma.ensa.dop.notification.dto;

import ma.ensa.dop.notification.entity.Notification;
import ma.ensa.dop.notification.entity.TypeNotification;

import java.time.Instant;

public record NotificationResponse(Long id, TypeNotification type, String titre, String message, String lien,
                                   Instant creeLe, boolean lue) {
    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitre(), n.getMessage(), n.getLien(),
            n.getCreeLe(), n.getLueLe() != null);
    }
}
