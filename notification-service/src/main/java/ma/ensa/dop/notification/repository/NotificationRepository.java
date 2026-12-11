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
import java.util.Set;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    boolean existsByCle(String cle);

    /** S32 - Clés des copies personnelles déjà faites des notifications de ressort ("ressort:<id>:<empreinte>"). */
    @Query("select n.cle from Notification n where n.destinataire = :destinataire and n.cle like 'ressort:%'")
    Set<String> clesCopiesRessort(@Param("destinataire") String destinataire);

    List<Notification> findByDestinataireOrderByCreeLeDescIdDesc(String destinataire, Pageable page);

    long countByDestinataireAndLueLeIsNull(String destinataire);

    Optional<Notification> findByIdAndDestinataire(Long id, String destinataire);

    @Modifying
    @Query("update Notification n set n.lueLe = :quand where n.destinataire = :destinataire and n.lueLe is null")
    int marquerToutesLues(@Param("destinataire") String destinataire, @Param("quand") Instant quand);
}
