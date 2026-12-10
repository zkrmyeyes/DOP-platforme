package ma.ensa.dop.assujettis.repository;

import ma.ensa.dop.assujettis.entity.MiseEnDemeureConstatee;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface MiseEnDemeureConstateeRepository extends JpaRepository<MiseEnDemeureConstatee, Long> {
    List<MiseEnDemeureConstatee> findByDeclarantEmailIn(Collection<String> emails);
}
