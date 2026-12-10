package ma.ensa.dop.workflow.repository;

import ma.ensa.dop.workflow.entity.Observation;
import ma.ensa.dop.workflow.entity.StatutDossier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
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

    /**
     * S37 - Observations sans réponse dont l'échéance de réponse tombe entre deux dates (incluses), pas encore mises
     * en demeure ni rappelées au déclarant.
     */
    @Query("""
        select o.id from Observation o
        where o.repondueLe is null and o.miseEnDemeureLe is null and o.rappelReponseLe is null
          and o.echeance between :debut and :fin and o.dossier.statut = :statut
        order by o.echeance asc, o.id asc""")
    List<Long> idsReponsesARappeler(@Param("debut") LocalDate debut, @Param("fin") LocalDate fin,
                                    @Param("statut") StatutDossier statut);

    /**
     * S37 - Mises en demeure non régularisées dont l'échéance de régularisation tombe entre deux dates (incluses),
     * pas encore rappelées au déclarant.
     */
    @Query("""
        select o.id from Observation o
        where o.repondueLe is null and o.miseEnDemeureLe is not null and o.rappelRegularisationLe is null
          and o.echeanceRegularisation between :debut and :fin and o.dossier.statut = :statut
        order by o.echeanceRegularisation asc, o.id asc""")
    List<Long> idsRegularisationsARappeler(@Param("debut") LocalDate debut, @Param("fin") LocalDate fin,
                                           @Param("statut") StatutDossier statut);

    /**
     * S37 - Note le rappel de réponse si l'observation attend toujours sa réponse (ni réponse, ni mise en demeure), si
     * son dossier a toujours ce statut et si le rappel n'est pas déjà parti ; 1 si le rappel est à envoyer, 0 sinon.
     */
    @Modifying
    @Query("""
        update Observation o set o.rappelReponseLe = :le
        where o.id = :id and o.repondueLe is null and o.miseEnDemeureLe is null and o.rappelReponseLe is null
          and o.dossier.id in (select d.id from Dossier d where d.statut = :statut)""")
    int noterRappelReponse(@Param("id") Long id, @Param("le") Instant le, @Param("statut") StatutDossier statut);

    /**
     * S37 - Note le rappel de régularisation si la mise en demeure n'est toujours pas régularisée, si son dossier a
     * toujours ce statut et si le rappel n'est pas déjà parti ; 1 si le rappel est à envoyer, 0 sinon.
     */
    @Modifying
    @Query("""
        update Observation o set o.rappelRegularisationLe = :le
        where o.id = :id and o.repondueLe is null and o.miseEnDemeureLe is not null
          and o.rappelRegularisationLe is null
          and o.dossier.id in (select d.id from Dossier d where d.statut = :statut)""")
    int noterRappelRegularisation(@Param("id") Long id, @Param("le") Instant le,
                                  @Param("statut") StatutDossier statut);
}
