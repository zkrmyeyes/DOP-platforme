package ma.ensa.dop.workflow.repository;

import ma.ensa.dop.workflow.entity.Dossier;
import ma.ensa.dop.workflow.entity.Ressort;
import ma.ensa.dop.workflow.entity.StatutDossier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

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
}
