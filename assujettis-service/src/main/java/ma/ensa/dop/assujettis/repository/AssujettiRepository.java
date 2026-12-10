package ma.ensa.dop.assujettis.repository;

import ma.ensa.dop.assujettis.entity.Assujetti;
import ma.ensa.dop.assujettis.entity.Categorie;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AssujettiRepository extends JpaRepository<Assujetti, Long> {
    Optional<Assujetti> findByCin(String cin);                       // upsert à l'import (S11)
    Optional<Assujetti> findFirstByEmailIgnoreCase(String email);    // vérification de l'agent (S12)
    List<Assujetti> findAllByOrderByNomAscPrenomAsc();               // liste visible (S11)
    List<Assujetti> findByCategorieOrderByNomAscPrenomAsc(Categorie categorie);   // filtre par catégorie (S69)
    List<Assujetti> findByEcheanceDeclarationLessThanEqualOrderByEcheanceDeclarationAsc(LocalDate limite); // S13

    /**
     * S37 - Agents dont l'échéance de déclaration tombe entre deux dates (incluses) et qui n'ont pas encore reçu de
     * rappel pour cette échéance. Seuls les identifiants : chacun est ensuite traité dans sa propre transaction.
     */
    @Query("""
        select a.id from Assujetti a
        where a.echeanceDeclaration between :debut and :fin
          and (a.rappelEcheance is null or a.rappelEcheance <> a.echeanceDeclaration)
        order by a.echeanceDeclaration asc, a.id asc""")
    List<Long> idsARappeler(@Param("debut") LocalDate debut, @Param("fin") LocalDate fin);

    /**
     * S37 - Note le rappel de cette échéance s'il n'est pas déjà parti et si l'échéance n'a pas changé entre-temps.
     * Renvoie 1 si le rappel est à envoyer, 0 sinon : un seul rappel, même avec plusieurs exemplaires du service.
     */
    @Modifying
    @Query("""
        update Assujetti a set a.rappelEcheance = :echeance
        where a.id = :id and a.echeanceDeclaration = :echeance
          and (a.rappelEcheance is null or a.rappelEcheance <> :echeance)""")
    int noterRappel(@Param("id") Long id, @Param("echeance") LocalDate echeance);
}
