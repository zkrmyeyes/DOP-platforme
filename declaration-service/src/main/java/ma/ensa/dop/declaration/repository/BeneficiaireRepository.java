package ma.ensa.dop.declaration.repository;

import ma.ensa.dop.declaration.entity.Beneficiaire;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BeneficiaireRepository extends JpaRepository<Beneficiaire, Long> {
    List<Beneficiaire> findByDeclarationIdOrderByIdAsc(Long declarationId);

    /** Un bénéficiaire n'est accessible QUE via sa propre déclaration. */
    Optional<Beneficiaire> findByIdAndDeclarationId(Long id, Long declarationId);

    long countByDeclarationId(Long declarationId);
}
