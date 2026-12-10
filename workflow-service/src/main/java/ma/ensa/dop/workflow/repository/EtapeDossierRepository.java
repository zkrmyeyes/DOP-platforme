package ma.ensa.dop.workflow.repository;

import ma.ensa.dop.workflow.entity.EtapeDossier;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EtapeDossierRepository extends JpaRepository<EtapeDossier, Long> {
    List<EtapeDossier> findByDossierIdOrderBySurvenueLeAscIdAsc(Long dossierId);
}
