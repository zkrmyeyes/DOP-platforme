package ma.ensa.dop.document.repository;

import ma.ensa.dop.document.entity.Recepisse;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RecepisseRepository extends JpaRepository<Recepisse, Long> {
    /** Le dépôt est identifié par la déclaration, son numéro de dépôt ET son déposant. */
    Optional<Recepisse> findByDeclarationIdAndNumeroDepotAndDeclarantEmail(Long declarationId, String numeroDepot,
                                                                         String declarantEmail);
}
