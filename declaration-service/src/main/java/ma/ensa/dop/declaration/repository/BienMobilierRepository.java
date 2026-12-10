package ma.ensa.dop.declaration.repository;

import ma.ensa.dop.declaration.entity.BienMobilier;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BienMobilierRepository extends JpaRepository<BienMobilier, Long> {
    List<BienMobilier> findByDeclarationIdOrderByIdAsc(Long declarationId);

    /** Un bien n'est accessible QUE via sa propre déclaration. */
    Optional<BienMobilier> findByIdAndDeclarationId(Long id, Long declarationId);

    long countByDeclarationId(Long declarationId);
}
