package ma.ensa.dop.workflow.repository;

import ma.ensa.dop.workflow.entity.Observation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ObservationRepository extends JpaRepository<Observation, Long> {
    List<Observation> findByDossierIdOrderByEmiseLeAscIdAsc(Long dossierId);

    /** Une observation n'est accessible QUE via son propre dossier. */
    Optional<Observation> findByIdAndDossierId(Long id, Long dossierId);
}
