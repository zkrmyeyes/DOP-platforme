package ma.ensa.dop.workflow.repository;

import ma.ensa.dop.workflow.entity.Rapprochement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RapprochementRepository extends JpaRepository<Rapprochement, Long> {
    /** S31 : un seul rapprochement par déclaration (résultat reçu deux fois = sans effet). */
    Optional<Rapprochement> findByDeclarationId(Long declarationId);

    /**
     * S32 - Réserve le rattachement du rapprochement à son dossier : une seule transaction y parvient (0 sinon), même
     * si le résultat et le dossier arrivent au même moment ou si deux instances du service le tentent.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Rapprochement r set r.annonceLe = :quand where r.id = :id and r.annonceLe is null")
    int reserverRattachement(@Param("id") Long id, @Param("quand") Instant quand);

    /** S32 - Rapprochements reçus avant l'ouverture de leur dossier et pas encore rattachés (rattrapage planifié). */
    @Query("""
        select r.id from Rapprochement r
        where r.annonceLe is null and exists (select d.id from Dossier d where d.declarationId = r.declarationId)
        order by r.id asc""")
    List<Long> idsARattacher();
}
