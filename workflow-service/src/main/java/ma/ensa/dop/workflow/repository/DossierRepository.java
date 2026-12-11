package ma.ensa.dop.workflow.repository;

import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.StatutDossier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DossierRepository extends JpaRepository<Dossier, Long> {
    /** S25 : un seul dossier par déclaration (annonce reçue deux fois = sans effet). */
    Optional<Dossier> findByDeclarationId(Long declarationId);

    /** ABAC : un magistrat n'atteint que les dossiers de son ressort (sinon 404, l'existence n'est pas révélée). */
    Optional<Dossier> findByIdAndRessort(Long id, Ressort ressort);

    /** S28 : le déclarant n'atteint que les dossiers de SES déclarations (sinon 404). */
    Optional<Dossier> findByIdAndDeclarantEmail(Long id, String declarantEmail);

    List<Dossier> findByDeclarantEmailOrderByOuvertLeDescIdDesc(String declarantEmail);

    Page<Dossier> findByRessort(Ressort ressort, Pageable page);

    Page<Dossier> findByRessortAndStatut(Ressort ressort, StatutDossier statut, Pageable page);

    /**
     * S35 - Dossiers du ressort par score de risque décroissant ; sans score (rapprochement attendu, ou reçu avant S34)
     * à la fin : -1 plutôt que "nulls last", que Hibernate omet quand il croit que la base range déjà les nuls ainsi.
     */
    @Query(value = """
        select d from Dossier d left join Rapprochement r on r.declarationId = d.declarationId
        where d.ressort = :ressort
        order by coalesce(r.scoreRisque, -1) desc, d.ouvertLe desc, d.id desc""",
        countQuery = "select count(d) from Dossier d where d.ressort = :ressort")
    Page<Dossier> parRisque(@Param("ressort") Ressort ressort, Pageable page);

    /** S35 - Idem, pour un statut donné. */
    @Query(value = """
        select d from Dossier d left join Rapprochement r on r.declarationId = d.declarationId
        where d.ressort = :ressort and d.statut = :statut
        order by coalesce(r.scoreRisque, -1) desc, d.ouvertLe desc, d.id desc""",
        countQuery = "select count(d) from Dossier d where d.ressort = :ressort and d.statut = :statut")
    Page<Dossier> parRisque(@Param("ressort") Ressort ressort, @Param("statut") StatutDossier statut, Pageable page);
}
