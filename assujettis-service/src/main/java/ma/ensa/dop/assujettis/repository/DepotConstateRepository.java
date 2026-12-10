package ma.ensa.dop.assujettis.repository;

import ma.ensa.dop.assujettis.entity.DepotConstate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface DepotConstateRepository extends JpaRepository<DepotConstate, Long> {
    List<DepotConstate> findByDeclarantEmailIn(Collection<String> emails);
}
