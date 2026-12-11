package ma.ensa.dop.workflow.repository;

import ma.ensa.dop.workflow.entity.Ecart;
import ma.ensa.dop.workflow.entity.NiveauRisque;
import ma.ensa.dop.workflow.entity.StatutEcart;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EcartRepository extends JpaRepository<Ecart, Long> {
    List<Ecart> findByRapprochementIdOrderByIdAsc(Long rapprochementId);

    /** Un écart n'est accessible QUE via le rapprochement de son propre dossier. */
    Optional<Ecart> findByIdAndRapprochementId(Long id, Long rapprochementId);

    long countByRapprochementId(Long rapprochementId);

    /**
     * Nombre d'écarts d'un statut donné et score de risque (S34, nul avant S34), par déclaration ; une déclaration
     * sans rapprochement n'apparaît pas.
     */
    interface CompteParDeclaration {
        Long getDeclarationId();
        Long getNombre();
        Integer getScoreRisque();
        NiveauRisque getNiveauRisque();
    }

    /** S32/S35 - Pour la liste des dossiers : écarts encore à examiner (0 si aucun) et score, par déclaration. */
    @Query("""
        select r.declarationId as declarationId, count(e.id) as nombre,
               r.scoreRisque as scoreRisque, r.niveauRisque as niveauRisque
        from Rapprochement r left join Ecart e on e.rapprochement = r and e.statut = :statut
        where r.declarationId in :declarations
        group by r.declarationId, r.scoreRisque, r.niveauRisque""")
    List<CompteParDeclaration> compterParDeclaration(@Param("declarations") Collection<Long> declarations,
                                                     @Param("statut") StatutEcart statut);
}
