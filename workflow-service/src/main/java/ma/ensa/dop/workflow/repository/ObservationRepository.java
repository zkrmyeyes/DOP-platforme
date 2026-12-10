package ma.ensa.dop.workflow.repository;

import ma.ensa.dop.workflow.entity.Observation;
import ma.ensa.dop.workflow.entity.StatutDossier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ObservationRepository extends JpaRepository<Observation, Long> {
    List<Observation> findByDossierIdOrderByEmiseLeAscIdAsc(Long dossierId);

    /** Une observation n'est accessible QUE via son propre dossier. */
    Optional<Observation> findByIdAndDossierId(Long id, Long dossierId);

    /**
     * S29 - Observations restées sans réponse après leur échéance (échéance strictement antérieure au jour donné :
     * le jour de l'échéance, le déclarant est encore dans le délai) et pas encore mises en demeure.
     * Seuls les identifiants : chacune est ensuite traitée dans sa propre transaction.
     */
    @Query("""
        select o.id from Observation o
        where o.repondueLe is null and o.miseEnDemeureLe is null and o.echeance < :jour and o.dossier.statut = :statut
        order by o.echeance asc, o.id asc""")
    List<Long> idsSansReponseApresEcheance(@Param("jour") LocalDate jour, @Param("statut") StatutDossier statut);

    /** S72 - Observation qui a valu la mise en demeure du dossier et attend encore la régularisation. */
    Optional<Observation> findFirstByDossierIdAndRepondueLeIsNullAndMiseEnDemeureLeIsNotNullOrderByIdDesc(Long dossierId);
}
