package ma.ensa.dop.document.repository;

import ma.ensa.dop.document.entity.PieceJustificative;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Toujours filtré par déclaration ET par déposant : même si un identifiant de déclaration était réutilisé
 * (base H2 de declaration-service réinitialisée seule), un utilisateur ne voit jamais les pièces d'un autre.
 */
public interface PieceJustificativeRepository extends JpaRepository<PieceJustificative, String> {
    List<PieceJustificative> findByDeclarationIdAndDeclarantEmailOrderByDeposeeLeAsc(Long declarationId, String declarantEmail);
    Optional<PieceJustificative> findByIdAndDeclarationIdAndDeclarantEmail(String id, Long declarationId, String declarantEmail);
    long countByDeclarationIdAndDeclarantEmail(Long declarationId, String declarantEmail);
}
