package ma.ensa.dop.notification.repository;

import ma.ensa.dop.notification.entity.NotificationRessort;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRessortRepository extends JpaRepository<NotificationRessort, Long> {
    boolean existsByCle(String cle);

    /** Les plus récentes d'un ressort : seules celles-ci sont copiées pour un magistrat (borne de volume). */
    List<NotificationRessort> findTop100ByRessortOrderByCreeLeDescIdDesc(String ressort);
}
