package ma.ensa.dop.commons.evenements;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EvenementSortantRepository extends JpaRepository<EvenementSortant, Long> {
    /** Prochain lot à relayer, dans l'ordre d'écriture. */
    List<EvenementSortant> findTop100ByOrderByIdAsc();
}
