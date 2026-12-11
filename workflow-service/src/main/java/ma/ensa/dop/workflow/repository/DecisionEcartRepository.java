package ma.ensa.dop.workflow.repository;

import ma.ensa.dop.workflow.entity.DecisionEcart;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface DecisionEcartRepository extends JpaRepository<DecisionEcart, Long> {
    /** S33 - Historique des décisions sur les écarts d'un rapprochement, du plus ancien au plus récent. */
    List<DecisionEcart> findByEcartIdInOrderByDecideLeAscIdAsc(Collection<Long> ecarts);
}
