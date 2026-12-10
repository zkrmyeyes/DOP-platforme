package ma.ensa.dop.notification.repository;

import ma.ensa.dop.notification.entity.Notification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    boolean existsByCle(String cle);

    List<Notification> findByDestinataireOrderByCreeLeDescIdDesc(String destinataire, Pageable page);

    long countByDestinataireAndLueLeIsNull(String destinataire);

    Optional<Notification> findByIdAndDestinataire(Long id, String destinataire);

    @Modifying
    @Query("update Notification n set n.lueLe = :quand where n.destinataire = :destinataire and n.lueLe is null")
    int marquerToutesLues(@Param("destinataire") String destinataire, @Param("quand") Instant quand);
}
