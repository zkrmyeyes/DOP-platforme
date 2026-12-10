package ma.ensa.dop.declaration.repository;

import ma.ensa.dop.declaration.entity.Revenu;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RevenuRepository extends JpaRepository<Revenu, Long> {
    List<Revenu> findByDeclarationIdOrderByIdAsc(Long declarationId);

    /** Un revenu n'est accessible QUE via sa propre déclaration. */
    Optional<Revenu> findByIdAndDeclarationId(Long id, Long declarationId);

    long countByDeclarationId(Long declarationId);
}
